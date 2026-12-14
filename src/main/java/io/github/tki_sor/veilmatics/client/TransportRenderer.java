package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TransportRenderer implements BlockEntityRenderer<TransportBlockEntity, TransportRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TRANSPORT.getId(),
                () -> (BlockEntityRendererProvider<TransportBlockEntity, State>) TransportRenderer::new);
    }

    private TransportRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float x, y, z;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TransportBlockEntity entity, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTicks, camera, overlay);
        state.item.clear();
        var level = entity.getLevel();
        if (level == null || entity.getBlockPos().getY() > WorkshopCutaway.ceiling()) return;
        var cargo = entity.cargo();
        if (cargo.isEmpty()) return;
        models.updateForTopItem(state.item, cargo, ItemDisplayContext.FIXED, level, null, 0);

        // 相邻格共用交接面。到期后停在出口，直到服务端同步移交。
        Direction exit = entity.getBlockState().getOptionalValue(TransportBlock.FACING).orElse(Direction.DOWN);
        float age = (level.getGameTime() - entity.receivedAt()) + partialTicks;
        float progress = Math.clamp(age / TransportBlock.INTERVAL, 0F, 1F);
        Direction side = progress < 0.5F ? entity.entrySide() : exit;
        float offset = Math.abs(progress - 0.5F);
        float beltHeight = 0.71F;
        float center = exit == Direction.DOWN ? 0.5F : beltHeight;
        state.x = 0.5F + side.getStepX() * offset;
        state.z = 0.5F + side.getStepZ() * offset;
        float edge = switch (side) {
            case UP -> 1F;
            case DOWN -> 0F;
            default -> beltHeight;
        };
        state.y = center + (edge - center) * offset * 2F;
        // 斜面两端分别与上下层平带共享交接高度。
        var slope = entity.getBlockState().getValueOrElse(TransportBlock.SLOPE, TransportBlock.Slope.FLAT);
        if (slope != TransportBlock.Slope.FLAT && side.getAxis().isHorizontal()) {
            state.y = beltHeight + (slope == TransportBlock.Slope.UP ? progress : 1F - progress);
        }
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.item.isEmpty()) return;
        poses.pushPose();
        poses.translate(state.x, state.y, state.z);
        poses.rotateDegrees(Axis.XP, 90F);
        poses.scale(0.4F, 0.4F, 0.4F);
        state.item.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poses.popPose();
    }
}
