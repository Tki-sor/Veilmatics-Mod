package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ChartRecorderBlock;
import io.github.tki_sor.veilmatics.server.ChartRecorderEntity;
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

/// Four mechanical styluses follow the visible terminal voltages. The sheet
/// advances locally; the server only sends the packed nibble positions.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ChartRecorderRenderer implements BlockEntityRenderer<ChartRecorderEntity, ChartRecorderRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PEN_BANK.getId(),
                () -> (BlockEntityRendererProvider<ChartRecorderEntity, State>) ignored -> new ChartRecorderRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, running;
        float step;
        long ink;
        boolean paper;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(ChartRecorderEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling()
                && pos.distToCenterSqr(eye) <= 26 * 26 && eye.y - pos.getY() > .36;
        if (!state.visible) return;
        state.running = unit.getBlockState().getValue(ChartRecorderBlock.MODE) == ChartRecorderBlock.INKING;
        state.paper = unit.getBlockState().getValue(ChartRecorderBlock.MODE) != ChartRecorderBlock.IDLE;
        state.ink = unit.pens();
        state.step = state.running ? ((level.getGameTime() & 7) + partial) / 8 : 0;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> bank(origin, out, state));
        poses.popPose();
    }

    private static final int[] CAP = {0xffa4eddb, 0xffffd182, 0xffedc2ff, 0xffff987c};
    private static final int[] STAIN = {0xff1a756e, 0xffa55a24, 0xff7c477d, 0xffa12f2e};

    private static void bank(PoseStack.Pose pose, VertexConsumer out, State state) {
        int light = state.lightCoords;
        for (int i = 0; i < 4; i++) {
            int level = (int) (state.ink >>> (4 * i)) & 15;
            float centre = 4.25f + i * 2.5f + (level / 15f - .5f) * 1.14f;
            LiquidMesh.volume(pose, out, light, centre - .52f, 8.41f, 6.1f, centre + .52f, 9.18f, 7.7f,
                    CAP[i], STAIN[i], 0xff24292f);
            LiquidMesh.volume(pose, out, light, centre - .17f, 7.24f, 7.49f, centre + .17f, 8.75f, 8.55f,
                    0xffffca77, 0xffb56f39, 0xff463331);
            if (!state.paper) continue;
            float prior = centre;
            for (int age = 0; age < 4; age++) {
                int v = (int) (state.ink >>> (16 * age + 4 * i)) & 15;
                float next = 4.25f + i * 2.5f + (v / 15f - .5f) * 1.14f;
                float z = 8.48f + .58f * age;
                LiquidMesh.cap(pose, out, light, next - .13f, 7.29f, z, next + .13f, z + .58f, STAIN[i]);
                if (prior != next) LiquidMesh.cap(pose, out, light, Math.min(prior, next) - .13f,
                        7.30f, z - .125f, Math.max(prior, next) + .13f, z + .125f, STAIN[i]);
                prior = next;
            }
        }
        if (state.running) {
            float scroll = 8.58f + 2.05f * state.step;
            for (int side = 0; side < 2; side++) {
                float x = side == 0 ? 3.06f : 12.63f;
                LiquidMesh.cap(pose, out, light, x, 7.3f, scroll, x + .31f, scroll + .22f, 0xff805a3b);
            }
            LiquidMesh.cap(pose, out, light, 13.83f, 8.55f, 6.3f + 2.15f * state.step,
                    14.35f, 6.55f + 2.15f * state.step, 0xffffdb78);
        }
    }
}
