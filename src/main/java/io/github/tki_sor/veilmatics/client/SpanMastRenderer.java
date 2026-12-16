package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SpanMastBlock;
import io.github.tki_sor.veilmatics.server.MastHead;
import io.github.tki_sor.veilmatics.simulation.SpanLoss;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Draw the entire catenary once from the sending end. The render bound reaches
/// into the next yard, so looking back up a wire does not require seeing its base.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SpanMastRenderer implements BlockEntityRenderer<MastHead, SpanMastRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.MAST_HEAD.getId(),
                () -> (BlockEntityRendererProvider<MastHead, State>) ignored -> new SpanMastRenderer());
    }

    private static final float OFFSET = 4.25f, RADIUS = .42f;
    private static final Identifier STRANDS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/span_metal.png");

    public static final class State extends BlockEntityRenderState {
        int distance;
        int load;
        float advance;
        Direction front = Direction.NORTH;
        SolidView eye = SolidView.RELATIVE;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public int getViewDistance() { return SpanLoss.BOOST_MAX + 32; }

    @Override public AABB getRenderBoundingBox(MastHead unit) {
        var state = unit.getBlockState();
        var box = new AABB(unit.getBlockPos());
        if (!state.hasProperty(SpanMastBlock.RECEIVE) || state.getValue(SpanMastBlock.RECEIVE)) return box;
        var line = state.getValue(SpanMastBlock.FACING).getOpposite();
        return box.expandTowards(line.getStepX() * SpanLoss.BOOST_MAX, 0, line.getStepZ() * SpanLoss.BOOST_MAX);
    }

    @Override public void extractRenderState(MastHead unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        state.distance = 0;
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        var block = unit.getBlockState();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling() || block.getValue(SpanMastBlock.RECEIVE)) return;
        int span = unit.visibleSpan();
        if (span == 0) return;
        state.distance = span;
        state.front = block.getValue(SpanMastBlock.FACING);
        state.load = block.getValue(SpanMastBlock.LOAD);
        state.eye = SolidView.facing(eye.x - pos.getX() - .5, eye.y - pos.getY() - .5, eye.z - pos.getZ() - .5,
                state.front.getStepX(), state.front.getStepZ());
        if (state.load == 0) return;
        int period = Math.max(48, 4 * span);
        long phase = level.getGameTime() + 17L * pos.getX() + 7L * pos.getY() + 31L * pos.getZ();
        state.advance = WorkshopMotion.reduced() ? .5f / state.load : (Math.floorMod(phase, period) + partial) / period;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.distance == 0) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.front.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(STRANDS),
                (origin, out) -> wires(origin, out, state));
        poses.popPose();
    }

    /// Both wires and their travelling contacts share one polygonal profile.
    /// The two crossing heights and all legal spans are independent of the world.
    private record Curve(float run, Section[] sections) {
        static final Curve[] HIGH = profiles(true), LOW = profiles(false);

        private static Curve[] profiles(boolean high) {
            var cache = new Curve[SpanLoss.BOOST_MAX + 1];
            for (int d = SpanLoss.MIN; d <= SpanLoss.BOOST_MAX; d++) {
                var parts = new Section[3 + (d + 3) / 4];
                float run = 16 * d - 10;
                float y = SpanLoss.height(high, d, 0), z = 5;
                for (int i = 0; i < parts.length; i++) {
                    float t = (i + 1f) / parts.length;
                    float endY = SpanLoss.height(high, d, t), endZ = 5 + t * run;
                    parts[i] = new Section(y, z, endY, endZ, (y - endY) / (endZ - z));
                    y = endY;
                    z = endZ;
                }
                cache[d] = new Curve(run, parts);
            }
            return cache;
        }

        float surface(float z) {
            int index = Math.min(sections.length - 1, (int)((z - 5) * sections.length / run));
            var part = sections[index];
            return part.y0 - part.slope * (z - part.z0) + RADIUS + .065f;
        }
    }

    private record Section(float y0, float z0, float y1, float z1, float slope) {}

    private static int wall(double eye, float centre) {
        return eye < centre - RADIUS ? 4 : eye > centre + RADIUS ? 8 : 0;
    }

    private static void wires(PoseStack.Pose pose, VertexConsumer out, State state) {
        var arc = (state.front.getAxis() == Direction.Axis.X ? Curve.HIGH : Curve.LOW)[state.distance];
        double eyeX = state.eye.x() - 8, eyeZ = state.eye.z() - 8;
        int left = wall(eyeX, -OFFSET), right = wall(eyeX, OFFSET);
        for (int i = 0; i < arc.sections.length; i++) {
            var part = arc.sections[i];
            double above = state.eye.y() - part.y0 + (eyeZ - part.z0) * part.slope;
            int deck = above < -RADIUS ? 1 : above > RADIUS ? 2 : 0;
            strand(pose, out, state.lightCoords, -OFFSET, part, i & 1, deck | left, false);
            strand(pose, out, state.lightCoords, OFFSET, part, i & 1, deck | right, true);
        }
        if (state.load == 0) return;
        /// One pair per paid two-kilowatt step, even when motion is reduced.
        int light = RunLight.WORK.still().light(state.lightCoords);
        float width = Math.min(4, arc.run / (2 * state.load));
        for (int i = 0; i < state.load; i++) {
            float t = state.advance + (float)i / state.load;
            if (t >= 1) t -= 1;
            float start = 5 + t * (arc.run - width), end = start + width;
            float y0 = arc.surface(start), y1 = arc.surface(end);
            streak(pose, out, -OFFSET, y0, start, y1, end, light);
            streak(pose, out, OFFSET, y0, start, y1, end, light);
        }
    }

    private static void streak(PoseStack.Pose pose, VertexConsumer out, float x,
                               float y0, float z0, float y1, float z1, int light) {
        var lamp = RunLight.WORK.still();
        float slope = (y0 - y1) / (z1 - z0);
        for (int i = 0; i < 4; i++) {
            boolean far = i == 1 || i == 2;
            out.addVertex(pose, i < 2 ? x - RADIUS : x + RADIUS, far ? y1 : y0, far ? z1 : z0)
                    .setColor(far ? lamp.top() : lamp.shade()).setUv(15.5f / 16, 15.5f / 16)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, slope);
        }
    }

    /// Adjacent sections share the same edge, without overlapping end caps.
    private static void strand(PoseStack.Pose pose, VertexConsumer out, int light, float x,
                               Section part, int v0, int visible, boolean returnSide) {
        while (visible != 0) {
            int face = Integer.numberOfTrailingZeros(visible);
            visible &= visible - 1;
            var corners = LiquidMesh.FACES[face];
            int tint = face == 1 ? 0xffffffff : face == 0 ? 0xff787878 : 0xffb9b9b9;
            float u = (face == 1 ? 0 : 2) + (returnSide ? 4 : 0);
            for (int i = 0; i < 4; i++) {
                int point = corners[i];
                boolean right = (point & 1) != 0, top = (point & 2) != 0, far = (point & 4) != 0;
                float edge = (face < 2 ? right : top) ? 1.94f : .06f;
                out.addVertex(pose, right ? x + RADIUS : x - RADIUS, (far ? part.y1 : part.y0) + (top ? RADIUS : -RADIUS),
                                far ? part.z1 : part.z0)
                        .setColor(tint).setUv((u + edge) / 16, (.06f + 15.88f * (far ? 1 - v0 : v0)) / 16)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, corners[4], corners[5], corners[5] * part.slope);
            }
        }
    }
}
