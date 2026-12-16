package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TallyCounterBlock;
import io.github.tki_sor.veilmatics.server.TallyCounterEntity;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Four geared wheels behind a slanted window. Only the changing decades roll.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TallyRenderer implements BlockEntityRenderer<TallyCounterEntity, TallyRenderer.State> {
    static final Identifier SPRITE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/tally_wheels.png");
    private static final float WINDOW = 9.6f;
    private static final float TOP = 8.66f;
    private static final float HEIGHT = 3.96f;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TALLY_MOVEMENT.getId(),
                () -> (BlockEntityRendererProvider<TallyCounterEntity, State>) ignored -> new TallyRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        int digits, tooth, lot;
        boolean visible, overflow, filtered, strike;
        Direction direction = Direction.NORTH;
        float phase;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(TallyCounterEntity meter, State state, float partial,
                                   Vec3 eye, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var pos = meter.getBlockPos();
        var level = meter.getLevel();
        var face = meter.getBlockState().getValue(TallyCounterBlock.FACING);
        double toward = (eye.x - pos.getX() - .5) * face.getStepX() + (eye.z - pos.getZ() - .5) * face.getStepZ();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling()
                && pos.distToCenterSqr(eye) <= 32 * 32 && eye.y - pos.getY() - toward > .7;
        if (!state.visible) return;
        state.direction = face;
        state.digits = (int) (meter.total() % 10000);
        state.overflow = meter.total() >= 10000;
        state.filtered = meter.sample() != null;
        state.tooth = meter.position();
        state.lot = meter.lot();
        state.strike = meter.getBlockState().getValue(TallyCounterBlock.POWERED);
        float elapsed = level.getGameTime() - meter.lastClick() - 1 + partial;
        float f = meter.lastClick() < 0 || elapsed < -1 || meter.total() == 0 ? 1 : Math.clamp(elapsed / 2.8f, 0, 1);
        state.phase = f * f * (3 - 2 * f);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.direction.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8, 0, -8);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SPRITE),
                (origin, sink) -> display(origin, sink, state));
        poses.popPose();
    }

    private static void display(PoseStack.Pose origin, VertexConsumer out, State state) {
        int light = state.lightCoords;
        var pose = origin.copy();
        pose.translate(8, 9.5f, 11);
        pose.rotateDegrees(Axis.XP, 45);
        pose.translate(-8, -9.5f, -11);
        LiquidMesh.cap(pose, out, light, 2.2f, 9.55f, 7.85f, 13.8f, 13.6f, 0xff111c23);
        int previous = (state.digits + 9999) % 10000;
        for (int wheel = 0, divisor = 1000; wheel < 4; wheel++, divisor /= 10) {
            int digit = state.digits / divisor % 10;
            int old = previous / divisor % 10;
            float x = 2.82f + 2.67f * wheel;
            if (old == digit || state.phase >= 1) {
                slice(pose, out, light, digit, x, TOP, 0, 1);
            } else {
                slice(pose, out, light, old, x, TOP, state.phase, 1);
                slice(pose, out, light, digit, x, TOP + HEIGHT * (1 - state.phase), 0, state.phase);
            }
        }
        if (state.overflow) LiquidMesh.cap(pose, out, light, 2.32f, WINDOW, 8.7f, 2.64f, 9.22f, 0xffffb65c);
        // The sliding brass tooth stays at the end stop until the next piece.
        LiquidMesh.cap(pose, out, light, 2.38f, 9.93f, 13.76f, 13.62f, 14.54f, 0xff182734);
        if (state.lot > 0) {
            float ratio = state.tooth / (float) state.lot;
            if (state.tooth > 0) {
                float from = (state.tooth - 1f) / state.lot;
                ratio = from + (ratio - from) * state.phase;
            }
            float offset = 2.54f + ratio * 10.18f;
            if (ratio > 0) LiquidMesh.cap(pose, out, light, 2.5f, 9.98f, 13.92f, offset, 14.38f, 0xff61c9bd);
            LiquidMesh.volume(pose, out, light, offset, 9.97f, 13.7f, offset + .7f, 10.28f, 14.6f,
                    0xffffe2ac, 0xffe7974c, 0xff733b30);
        }
        float raised = 1.8f * state.phase * (1 - state.phase);
        LiquidMesh.volume(origin, out, light, 6.5f, 12.34f, 5.4f, 9.5f, 12.56f + raised, 7.3f,
                state.filtered ? 0xff7be2cf : 0xffffcb78, 0xff965234, 0xff522a26);
        if (state.strike)
            LiquidMesh.cap(origin, out, light, 6.28f, 3.52f, 13.75f, 9.72f, 15.25f, 0xffff6042);
    }

    /// Clip a glyph's vertical UVs instead of stretching it when a wheel crosses the aperture.
    /// A matched two-wheel register for nearby tabletop instruments.
    static void pair(PoseStack.Pose pose, VertexConsumer out, int light, int count, float x, float y, float z) {
        for (int i = 0; i < 2; i++) {
            int digit = (i == 0 ? count / 10 : count) % 10;
            wheel(pose, out, light, digit, x - 1.85f + 2 * i, y, z, 1.7f, 2.8f, 0, 1);
        }
    }

    /// Five flush wheels for an integer threshold. Darken leading zeros.
    static void setting(PoseStack.Pose pose, VertexConsumer out, int light, int count, float x, float y, float z) {
        for (int i = 0, power = 10_000; i < 5; i++, power /= 10) {
            if (count < power && power != 1) continue;
            wheel(pose, out, light, count / power % 10, x - 4.28f + 1.75f * i, y, z, 1.56f, 2.72f, 0, 1);
        }
    }

    private static void slice(PoseStack.Pose pose, VertexConsumer out, int light, int digit,
                              float x, float top, float start, float end) {
        wheel(pose, out, light, digit, x, WINDOW, top, 2.31f, HEIGHT, start, end);
    }

    private static void wheel(PoseStack.Pose pose, VertexConsumer out, int light, int digit, float x, float y,
                              float top, float width, float height, float start, float end) {
        if (end - start < .001f) return;
        float bottom = top + height * (end - start);
        float u = digit % 4 * 4f;
        float v = digit / 4 * 5f;
        for (int i = 0; i < 4; i++) {
            boolean low = i == 1 || i == 2;
            out.addVertex(pose, i < 2 ? x : x + width, y, low ? bottom : top)
                    .setColor(0xffffffff)
                    .setUv((u + (i < 2 ? .02f : 2.98f)) / 16, (v + .02f + (low ? end : start) * 4.96f) / 16)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
        }
    }
}
