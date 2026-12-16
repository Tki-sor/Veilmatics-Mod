package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CamDrumBlock;
import io.github.tki_sor.veilmatics.server.CamDrumEntity;
import io.github.tki_sor.veilmatics.simulation.CamScore;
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

/// A split travelling sleeve crosses the eight cam wheels. A return stroke ducks
/// underneath instead of appearing to activate the intervening positions backwards.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CamDrumRenderer implements BlockEntityRenderer<CamDrumEntity, CamDrumRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.CAM_DRIVE.getId(),
                () -> (BlockEntityRendererProvider<CamDrumEntity, State>) ignored -> new CamDrumRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible;
        CamScore score = CamScore.SHUTTLE;
        int step;
        float stroke;
        Direction front = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(CamDrumEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling()
                && pos.distToCenterSqr(eye) <= 28 * 28 && eye.y - pos.getY() > .43;
        if (!state.visible) return;
        state.front = unit.getBlockState().getValue(CamDrumBlock.FACING);
        state.score = unit.score();
        state.step = unit.step();
        float age = level.getGameTime() - unit.strike() + partial;
        float t = state.step < 0 || age < -1 ? 1 : Math.clamp(age / 2.6f, 0, 1);
        state.stroke = t * t * (3 - 2 * t);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.front.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8, 0, -8);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> display(origin, out, state));
        poses.popPose();
    }

    private static void display(PoseStack.Pose pose, VertexConsumer out, State state) {
        int light = state.lightCoords;
        float recoil = state.stroke * (1 - state.stroke);
        for (int index = 0; index < CamScore.STEPS; index++) {
            int mask = state.score.contacts(index);
            float x = 2.72f + index * 1.32f;
            boolean running = index < state.score.span();
            for (int bank = 0; bank < 2; bank++) {
                boolean left = bank == 0;
                if ((mask & (left ? CamScore.LEFT : CamScore.RIGHT)) == 0) continue;
                float z = left ? 5.29f : 8.59f;
                if (!running) {
                    LiquidMesh.cap(pose, out, light, x + .18f, 9.57f, z, x + 1.15f, z + 1.98f, 0xff5a7071);
                    continue;
                }
                float y = 10.24f - (index == state.step ? recoil * 1.9f : 0);
                LiquidMesh.volume(pose, out, light, x + .12f, 9.51f, z, x + 1.2f, y, z + 2.12f,
                        left ? 0xff7be6c6 : 0xffffca75, left ? 0xff268574 : 0xffbc683c, 0xff263038);
            }
        }
        float x = state.step < 0 ? 1.15f : 2.74f + 1.32f * state.step - (1 - state.stroke) * 1.32f;
        float h = state.step < 0 ? 10.98f : 10.88f + recoil * 1.3f;
        LiquidMesh.volume(pose, out, light, x, 10.12f, 7.36f, x + 1.26f, h, 8.64f,
                state.step == -1 ? 0xff6a7c80 : 0xffffdb95, 0xffb86635, 0xff592a24);
        if (state.step >= 0) LiquidMesh.cap(pose, out, light, x + .36f, h + .03f, 7.38f,
                x + .9f, 8.62f, 0xffef6647);
        if (state.score.span() < CamScore.STEPS) {
            x = 2.72f + 1.32f * state.score.span();
            LiquidMesh.volume(pose, out, light, x - .08f, 9.9f, 7.1f, x + .18f, 10.85f, 8.9f,
                    0xffd7b8e4, 0xff874e74, 0xff48324a);
        }
    }
}
