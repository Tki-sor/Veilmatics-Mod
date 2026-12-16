package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TapeSplicerBlock;
import io.github.tki_sor.veilmatics.server.TapeSplicerEntity;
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

/// Press and feed stroke are driven by the last successful print. Distant
/// desks keep their baked spindle flags, never a live scanning animation.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TapeSplicerRenderer implements BlockEntityRenderer<TapeSplicerEntity, TapeSplicerRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SPLICE_BED.getId(),
                () -> (BlockEntityRendererProvider<TapeSplicerEntity, State>) ignored -> new TapeSplicerRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible;
        float phase;
        int racks;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(TapeSplicerEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling()
                && pos.distToCenterSqr(eye) <= 26 * 26 && eye.y - pos.getY() > .28;
        if (!state.visible) return;
        state.racks = unit.getBlockState().getValue(TapeSplicerBlock.SPOOLS);
        long elapsed = level.getGameTime() - unit.stroke();
        state.phase = elapsed < 0 || elapsed >= TapeSplicerEntity.STROKE ? -1
                : (elapsed + partial) / TapeSplicerEntity.STROKE;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> drive(origin, out, state));
        poses.popPose();
    }

    private static void drive(PoseStack.Pose pose, VertexConsumer out, State state) {
        int light = state.lightCoords;
        float p = state.phase;
        float pressure = p < 0 ? 0 : Math.clamp(Math.min(6 * p, 3.4f - p * 6), 0, 1);
        float bed = 6.11f - pressure * .69f;
        LiquidMesh.volume(pose, out, light, 2.87f, bed, 10.23f, 13.13f, 7.59f, 11.68f,
                0xffa8beb6, 0xffd99444, 0xff863e28);
        LiquidMesh.volume(pose, out, light, 2.97f, bed - .11f, 11.1f, 13.03f, bed + .22f, 11.92f,
                0xffabc9be, 0xff66838a, 0xff313a42);
        for (int i = 0; i < 5; i++) {
            float x = 3.88f + i * 2;
            LiquidMesh.volume(pose, out, light, x, bed + .24f, 11.67f, x + .32f, bed + .71f, 11.71f,
                    0xff684332, 0xff643224, 0xff48291c);
        }
        if (state.racks == 0 || p < .22f) return;
        float end = 11.6f + Math.min(1, (p - .22f) * 1.85f) * 3.97f;
        float start = p < .8f ? 11.28f : 11.28f + (p - .8f) * 21f;
        if (end <= start) return;
        LiquidMesh.volume(pose, out, light, 5.93f, 5.24f, start, 10.07f, 5.39f, end,
                0xffffe9b0, 0xffe8b776, 0xffb16c42);
        for (int i = 0; i < 4; i++) {
            float x = 6.33f + i;
            if (end - .26f > start) LiquidMesh.cap(pose, out, light, x, 5.42f,
                    Math.max(start, end - (i % 2 == 0 ? 3.01f : 1.94f)), x + .33f, end - .26f,
                    i % 2 == 0 ? 0xff185954 : 0xff8b5131);
        }
    }
}
