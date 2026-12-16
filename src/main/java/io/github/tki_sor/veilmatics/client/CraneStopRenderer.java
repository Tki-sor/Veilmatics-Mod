package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CraneStopBlock;
import io.github.tki_sor.veilmatics.server.CraneStopEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The printed intake target sits on the rail. The two aisles can read
/// opposite sides of the plate without any HUD or a floating world label.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CraneStopRenderer implements BlockEntityRenderer<CraneStopEntity, CraneStopRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.CRANE_STOP_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<CraneStopEntity, State>) CraneStopRenderer::new);
    }

    private CraneStopRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final LandingTicket ticket = new LandingTicket();
        int goal;
        boolean close, supply;
        float yaw;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(CraneStopEntity marker, State state, float partial, Vec3 camera,
                                   ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(marker, state, partial, camera, overlay);
        state.goal = 0;
        state.ticket.clear();
        var p = marker.getBlockPos();
        var level = marker.getLevel();
        if (level == null || p.getY() > WorkshopCutaway.ceiling() || marker.goal() == 0) return;
        double distance = camera.distanceToSqr(p.getX() + .5, p.getY() + .5, p.getZ() + .5);
        if (distance > 28 * 28) return;
        var order = marker.item();
        if (order == null || order == Items.AIR) return;
        boolean alongX = marker.getBlockState().getValue(CraneStopBlock.AXIS) == Direction.Axis.X;
        state.yaw = alongX ? -90 : 0;
        state.close = distance < 15 * 15;
        state.goal = marker.goal();
        state.supply = marker.getBlockState().getValue(CraneStopBlock.SOURCE);
        state.ticket.extract(order, models, level, Direction.SOUTH);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (state.goal == 0) return;
        poses.pushPose();
        poses.translate(.5F, 0F, .5F);
        poses.rotateDegrees(Axis.YP, state.yaw);
        poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
        state.ticket.drawAt(poses, out, state.lightCoords, 0F, 4.28125F, -.25F, 5.75F);
        if (state.close) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(EnamelType.FIGURES), (pose, mesh) -> {
                EnamelType.print(pose, mesh, state.lightCoords, 0, 4.285F, 5.125F, state.goal, state.supply ? 0xFF9BF2DA : 0xFFFFD68D);
            });
            poses.rotateDegrees(Axis.YP, 180);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(EnamelType.FIGURES), (pose, mesh) -> {
                EnamelType.print(pose, mesh, state.lightCoords, 0, 4.285F, 5.375F, state.goal, state.supply ? 0xFF9BF2DA : 0xFFFFD68D);
            });
        }
        poses.popPose();
    }
}
