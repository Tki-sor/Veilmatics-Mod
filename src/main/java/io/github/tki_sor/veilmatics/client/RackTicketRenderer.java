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
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Only a deliberately posted sample is visible to passers-by. Empty frames
/// and distant banks need no dynamic geometry or item resolution.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RackTicketRenderer implements BlockEntityRenderer<PalletRackEntity, RackTicketRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PALLET_STORE.getId(),
                () -> (BlockEntityRendererProvider<PalletRackEntity, State>) RackTicketRenderer::new);
    }

    private RackTicketRenderer(BlockEntityRendererProvider.Context context) { this.icons = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState card;
        Direction facing;
        boolean front;
        boolean lid;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(PalletRackEntity bay, State state, float partial, Vec3 camera,
                                   ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(bay, state, partial, camera, overlay);
        state.card = null;
        var level = bay.getLevel();
        var pos = bay.getBlockPos();
        if (bay.tag() == Items.AIR || level == null || pos.getY() > WorkshopCutaway.ceiling()
                || pos.distToCenterSqr(camera) > 28 * 28) return;
        state.facing = bay.getBlockState().getValue(PalletFrameBlock.FACE);
        double front = (camera.x() - pos.getX() - .5) * state.facing.getStepX()
                + (camera.z() - pos.getZ() - .5) * state.facing.getStepZ();
        state.front = front >= 4.75 / 16;
        /// Only the exposed end of a bank carries the duplicate stencil.
        /// A cutaway through a tall rack exposes the chosen level instead.
        state.lid = camera.y() > pos.getY() + 1
                && (pos.getY() == WorkshopCutaway.ceiling() || level.isEmptyBlock(pos.above()));
        if (!state.front && !state.lid) return;
        state.card = icons.icon(bay.tag(), level);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.card == null) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, -state.facing.toYRot());
        poses.scale(.0625F, .0625F, .0625F);
        if (state.lid) {
            poses.pushPose();
            poses.translate(0, 15.91F, -1.5F);
            CarriedPart.hold(state.card, poses, collector, state.lightCoords, 5.75F, .14F, 0);
            poses.popPose();
        }
        if (state.front) {
            poses.translate(0, 13, 4.875F);
            CarriedPart.hold(state.card, poses, collector, state.lightCoords, 3.75F, .18F, 90);
        }
        poses.popPose();
    }
}
