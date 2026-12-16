package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PalletFrameBlock;
import io.github.tki_sor.veilmatics.server.PalletRackEntity;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Only a deliberately posted sample is visible to passers-by. Empty frames
/// and distant banks need no dynamic geometry or item resolution.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RackTicketRenderer implements BlockEntityRenderer<PalletRackEntity, RackTicketRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PALLET_STORE.getId(),
                () -> (BlockEntityRendererProvider<PalletRackEntity, State>) RackTicketRenderer::new);
    }

    private RackTicketRenderer(BlockEntityRendererProvider.Context context) { this.models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState card = new ItemStackRenderState();
        Direction facing;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(PalletRackEntity bay, State state, float partial, Vec3 camera,
                                   ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(bay, state, partial, camera, overlay);
        state.card.clear();
        if (bay.tag() == Items.AIR || bay.getLevel() == null
                || camera.distanceToSqr(Vec3.atCenterOf(bay.getBlockPos())) > 28 * 28) return;
        state.facing = bay.getBlockState().getValue(PalletFrameBlock.FACE);
        models.updateForTopItem(state.card, new ItemStack(bay.tag()), ItemDisplayContext.FIXED, bay.getLevel(), null, 0);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.card.isEmpty()) return;
        poses.pushPose();
        poses.translate(.5F, 13F / 16, .5F);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        poses.translate(0, 0, -5F / 16);
        poses.rotateDegrees(Axis.YP, 180);
        poses.scale(5.4F / 16, 5.4F / 16, .18F / 16);
        state.card.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poses.popPose();
    }
}
