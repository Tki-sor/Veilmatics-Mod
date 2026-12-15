package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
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

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class VesselRenderer implements BlockEntityRenderer<ProcessBuffer, VesselRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PROCESS_BUFFER.getId(),
                () -> (BlockEntityRendererProvider<ProcessBuffer, State>) context -> new VesselRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        float level, mark;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(ProcessBuffer entity, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partial, camera, overlay);
        state.level = state.mark = 0;
        if (entity.getBlockPos().getY() > WorkshopCutaway.ceiling()) return;
        if (entity.getBlockState().getBlock() instanceof SurgeTankBlock) {
            state.level = (float) entity.waterMb() / ProcessWater.RESERVE_MB;
            state.mark = entity.floorBuckets() / 16f;
        }
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (state.level <= 0 && state.mark <= 0) return;
        int light = state.lightCoords;
        float fill = state.level, mark = state.mark;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            if (fill > 0) {
                float top = .128f + fill * .744f;
                LiquidMesh.volume(pose, sink, light, .134f,.127f,.134f,.866f,top,.866f,
                        0xFF4BDDFC,0xFF1480B9,0xFF10457A);
                LiquidMesh.volume(pose, sink, light, .131f,Math.max(.127f,top-.025f),.131f,.869f,top+.001f,.869f,
                        0xFF6CE8FC,0xFF39CBEB,0xFF188DCD);
            }
            if (mark > 0) {
                float y = .128f + mark * .735f;
                LiquidMesh.volume(pose, sink, light, .115f,y-.012f,.115f,.885f,y+.012f,.885f,
                        0xFFFFCE72,0xFFF69040,0xFFBB5028);
            }
        });
    }
}
