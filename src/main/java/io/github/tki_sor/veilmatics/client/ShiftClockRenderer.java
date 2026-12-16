package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ShiftClockBlock;
import io.github.tki_sor.veilmatics.server.ShiftClockEntity;
import net.minecraft.core.Direction;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Blue steel follows game time; the shorter cinnabar hand measures only
/// credited units. The hands and the block model rotate about the same trunnion.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ShiftClockRenderer implements BlockEntityRenderer<ShiftClockEntity, ShiftClockRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SHIFT_ESCAPEMENT.getId(),
                () -> (BlockEntityRendererProvider<ShiftClockEntity, State>) ignored -> new ShiftClockRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, close;
        float time, yield;
        int pieces;
        Direction front = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(ShiftClockEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        double distance = pos.distToCenterSqr(eye);
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && distance <= 40 * 40;
        if (!state.visible) return;
        var face = unit.getBlockState().getValue(ShiftClockBlock.FACING);
        state.front = face.getAxis().isHorizontal() ? face : Direction.NORTH;
        state.close = distance <= 19 * 19;
        state.time = unit.dial(level.getGameTime(), partial);
        state.yield = unit.fill();
        state.pieces = Math.min(9999, unit.reading());
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.front.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8, 0, -8);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> dial(origin, out, state));
        if (state.close) collector.submitCustomGeometry(poses, RenderTypes.entitySolid(TallyRenderer.SPRITE),
                (origin, out) -> {
                    TallyRenderer.pair(origin, out, state.lightCoords, state.pieces / 100, 6, 5.19f, 12.38f);
                    TallyRenderer.pair(origin, out, state.lightCoords, state.pieces % 100, 10, 5.19f, 12.38f);
                });
        poses.popPose();
    }

    private static void dial(PoseStack.Pose origin, VertexConsumer out, State s) {
        int light = s.lightCoords;
        var face = origin.copy();
        face.translate(8, 10, 7);
        face.rotateDegrees(Axis.XP, 22.5f);
        var minute = face.copy();
        minute.rotateDegrees(Axis.YP, -360 * s.time);
        LiquidMesh.volume(minute, out, light, -.34f,.08f,-4.6f,.34f,.34f,1.1f,
                0xff103754,0xff112635,0xff0c1723);
        var pointer = face.copy();
        pointer.rotateDegrees(Axis.YP, -360 * s.yield);
        LiquidMesh.volume(pointer, out, light, -.4f,.4f,-3.5f,.4f,.65f,.9f,
                0xffd34425,0xff9d2814,0xff6f1d11);
        if (!s.close) return;
        LiquidMesh.volume(face, out, light, -.62f,.7f,-.62f,.62f,1.22f,.62f,
                0xffffdf95,0xffc8772e,0xff784128);
        LiquidMesh.volume(minute, out, light, -.14f,.35f,-4.16f,.14f,.38f,-1.04f,
                0xff4096ba,0xff195575,0xff105064);
    }
}
