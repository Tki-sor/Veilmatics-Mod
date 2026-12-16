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

    private static final Identifier STRANDS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/span_metal.png");

    public static final class State extends BlockEntityRenderState {
        int distance;
        int load;
        float advance;
        Direction front = Direction.NORTH;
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
        state.advance = (Math.floorMod(level.getGameTime(), 24) + partial) / 24;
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

    private static void wires(PoseStack.Pose pose, VertexConsumer out, State state) {
        boolean high = state.front.getAxis() == Direction.Axis.X;
        int steps = 3 + (state.distance + 3) / 4;
        float run = 16 * state.distance - 10;
        float y = SpanLoss.height(high, state.distance, 0);
        float z = 5;
        float v = 0;
        for (int i = 1; i <= steps; i++) {
            float t = (float)i / steps;
            float nextY = SpanLoss.height(high, state.distance, t);
            float nextZ = 5 + t * run;
            float nextV = i % 2 == 0 ? 0 : 1;
            strand(pose, out, state.lightCoords, -4.25f, y, z, v, nextY, nextZ, nextV, false);
            strand(pose, out, state.lightCoords, 4.25f, y, z, v, nextY, nextZ, nextV, true);
            y = nextY;
            z = nextZ;
            v = nextV;
        }
        if (state.load == 0) return;
        /// One pair of traveling glints per two-kilowatt step. Nothing is drawn
        /// on a dormant wire, even if the supply side has a full buffer.
        for (int i = 0; i < state.load; i++) {
            float t = (i + state.advance) / state.load;
            float step = t * steps;
            int index = Math.min(steps - 1, (int)step);
            float a = SpanLoss.height(high, state.distance, (float)index / steps);
            float b = SpanLoss.height(high, state.distance, (float)(index + 1) / steps);
            float top = a + (b - a) * (step - index) + .53f;
            float start = 5 + t * (run - 4);
            streak(pose, out, -4.25f, top, start);
            streak(pose, out, 4.25f, top, start);
        }
    }

    private static void streak(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z) {
        for (int i = 0; i < 4; i++) {
            boolean far = i == 1 || i == 2;
            out.addVertex(pose, i < 2 ? x - .525f : x + .525f, y, far ? z + 4 : z)
                    .setColor(far ? 0xffffedac : 0xffb36039).setUv(15.5f / 16, 15.5f / 16)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose, 0, 1, 0);
        }
    }

    /// The two long sides share each subdivision exactly. Avoid overlapping
    /// capped rods and the dark seam a join every block would leave behind.
    private static void strand(PoseStack.Pose pose, VertexConsumer out, int light, float x,
                               float y0, float z0, float v0, float y1, float z1, float v1, boolean returnSide) {
        float slope = (y0 - y1) / (z1 - z0);
        for (int face = 0; face < 4; face++) {
            var corners = LiquidMesh.FACES[face];
            int tint = face == 1 ? 0xffffffff : face == 0 ? 0xff787878 : 0xffb9b9b9;
            float u = (face == 1 ? 0 : 2) + (returnSide ? 4 : 0);
            for (int i = 0; i < 4; i++) {
                int point = corners[i];
                boolean right = (point & 1) != 0, top = (point & 2) != 0, far = (point & 4) != 0;
                float edge = (face < 2 ? right : top) ? 1.94f : .06f;
                out.addVertex(pose, right ? x + .42f : x - .42f, (far ? y1 : y0) + (top ? .42f : -.42f),
                                far ? z1 : z0)
                        .setColor(tint).setUv((u + edge) / 16, (.06f + 15.88f * (far ? v1 : v0)) / 16)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, corners[4], corners[5], corners[5] * slope);
            }
        }
    }
}
