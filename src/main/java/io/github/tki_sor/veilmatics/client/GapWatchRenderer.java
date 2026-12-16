package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.GapWatchBlock;
import io.github.tki_sor.veilmatics.server.GapWatchEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Only a nearby observer needs a hand. The copper bezel, signal lamps and
/// raised red flags are baked and remain legible farther down the assembly line.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class GapWatchRenderer implements BlockEntityRenderer<GapWatchEntity, GapWatchRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.GAP_DRIVE.getId(),
                () -> (BlockEntityRendererProvider<GapWatchEntity, State>) ignored -> new GapWatchRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, late;
        float angle;
        Direction front = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(GapWatchEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling()
                && pos.distToCenterSqr(eye) <= 26 * 26 && eye.y - pos.getY() > .45;
        if (!state.visible) return;
        var block = unit.getBlockState();
        state.front = block.getValue(GapWatchBlock.FACING);
        int mode = block.getValue(GapWatchBlock.PHASE);
        float progress = 0;
        state.late = mode == GapWatchBlock.LATE;
        if (state.late) progress = 1;
        else if (mode >= GapWatchBlock.LEARN) progress = (mode - GapWatchBlock.LEARN) / 3f;
        else if (mode == GapWatchBlock.WATCH && unit.watch().armed()) {
            float elapsed = level.getGameTime() - unit.watch().last() + partial;
            progress = Math.clamp(elapsed / unit.watch().limit(), 0, 1);
        }
        state.angle = 130 - 260 * progress;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.front.toYRot() + state.angle);
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> hand(origin, out, state));
        poses.popPose();
    }

    private static void hand(PoseStack.Pose pose, VertexConsumer out, State state) {
        int light = state.lightCoords;
        int tip = state.late ? 0xfffb7143 : 0xffffe09a;
        LiquidMesh.volume(pose, out, light, -.31f, 7.48f, -4.39f, .31f, 7.72f, 1.62f,
                tip, 0xffad5b32, 0xff49292a);
        LiquidMesh.volume(pose, out, light, -.55f, 7.5f, -4.85f, .55f, 7.79f, -3.84f,
                state.late ? 0xffffa069 : 0xffdefff1, 0xff7e623e, 0xff4a2c25);
        LiquidMesh.volume(pose, out, light, -.88f, 7.39f, -.88f, .88f, 8.18f, .88f,
                0xffffc367, 0xffb46131, 0xff462128);
        LiquidMesh.cap(pose, out, light, -.49f, 8.2f, -.14f, .49f, .14f, 0xff704128);
    }
}
