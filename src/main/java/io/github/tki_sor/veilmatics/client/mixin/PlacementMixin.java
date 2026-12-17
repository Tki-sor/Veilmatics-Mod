package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.tki_sor.veilmatics.client.BeltDrawing;
import io.github.tki_sor.veilmatics.client.BucketPointer;
import io.github.tki_sor.veilmatics.client.CameraController;
import io.github.tki_sor.veilmatics.client.ClientEntry;
import io.github.tki_sor.veilmatics.server.RailSleeper;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.client.PlanPlacement;
import io.github.tki_sor.veilmatics.client.WorkshopMode;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BottleItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.PlaceOnFluidBlockItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class PlacementMixin {
    // Cancelling inside performUseItemOn would still send the use packet to the server.
    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void veilmatics$guardLayer(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                       CallbackInfoReturnable<InteractionResult> cir) {
        ClientEntry.syncPlacement();
        if (!CameraController.controlsActive() || player.isSpectator()) return;
        // A stale block hit from the last build frame must never send a use-on packet.
        if (WorkshopMode.combat()) {
            cir.setReturnValue(InteractionResult.PASS);
            return;
        }
        var stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof BlockItem item)) return;
        boolean belt = item instanceof TransportBlock.BeltItem && hand == InteractionHand.MAIN_HAND;
        if (!belt && !CameraController.planning()) return;
        // An in-place retrofit targets the selected layer, not the face above.
        if (player.isSecondaryUseActive() && hit.getBlockPos().getY() == CameraController.layer()
                && RailSleeper.preview(player.level(), hit.getBlockPos(), stack) != null) return;

        var context = new BlockPlaceContext(player, hand, stack, hit);
        if (!context.canPlace()) return;
        var placement = item.updatePlacementContext(context);
        if (placement == null) return;
        if (!CameraController.planning() || placement.getClickedPos().getY() == CameraController.layer()
                || PlanPlacement.authorized(hand, hit, placement.getClickedPos())) {
            if (belt && !BeltDrawing.submit(hand, hit, placement)) {
                player.sendOverlayMessage(BeltDrawing.problem());
                cir.setReturnValue(InteractionResult.FAIL);
            }
            return;
        }

        player.sendOverlayMessage(Component.translatable("hud.veilmatics.outside_layer"));
        cir.setReturnValue(InteractionResult.FAIL);
    }

    // MISS and PASS fall through to a separate packet with player rotation, not the cursor hit.
    @WrapMethod(method = "useItem")
    private InteractionResult veilmatics$useAtCursor(Player player, InteractionHand hand,
                                                     Operation<InteractionResult> original) {
        return BucketPointer.use(player, hand, original);
    }

    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void veilmatics$guardFallback(Player player, InteractionHand hand,
                                          CallbackInfoReturnable<InteractionResult> cir) {
        if (!CameraController.controlsActive() || player.isSpectator()) return;
        var stack = player.getItemInHand(hand);
        if (!WorkshopMode.combat() && stack.has(DataComponents.KINETIC_WEAPON)) {
            cir.setReturnValue(InteractionResult.PASS);
            return;
        }
        if (!CameraController.planning() && !WorkshopMode.combat()) return;
        var item = stack.getItem();
        if (item instanceof BucketItem || item instanceof BoatItem || item instanceof SpawnEggItem
                || item instanceof BottleItem || item instanceof PlaceOnFluidBlockItem
                || (item instanceof BlockItem && !stack.has(DataComponents.CONSUMABLE))) {
            if (WorkshopMode.combat()) {
                cir.setReturnValue(InteractionResult.PASS);
                return;
            }
            player.sendOverlayMessage(Component.translatable("hud.veilmatics.cursor_use"));
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
