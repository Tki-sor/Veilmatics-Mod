package io.github.tki_sor.veilmatics.research.mixin;
import io.github.tki_sor.veilmatics.server.RotaryTippler;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Keep the original wagon authoritative. Neither an existing menu nor a new one can take its load into a player inventory while clamped.
@Mixin(AbstractMinecartContainer.class)
abstract class ClampedCartMenuMixin {
    @Inject(method="stillValid",at=@At("HEAD"),cancellable=true)
    private void veilmatics$heldSlot(Player p,CallbackInfoReturnable<Boolean> r){
        if((Object)this instanceof MinecartChest car && RotaryTippler.held(car))r.setReturnValue(false);
    }
    @Inject(method="createMenu(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/inventory/AbstractContainerMenu;",at=@At("HEAD"),cancellable=true)
    private void veilmatics$heldLid(int id,Inventory inv,Player p,CallbackInfoReturnable<AbstractContainerMenu> r){
        if((Object)this instanceof MinecartChest car && RotaryTippler.held(car))r.setReturnValue(null);
    }
}
