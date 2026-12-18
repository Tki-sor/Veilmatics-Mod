package io.github.tki_sor.veilmatics.research.mixin;

import io.github.tki_sor.veilmatics.server.RotaryTippler;
import net.minecraft.world.Container;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Ordinary funnels cannot acquire a parked wagon while its rim clamps are shut.
@Mixin(HopperBlockEntity.class)
abstract class HopperTipplerMixin {
    @Inject(method="getEntityContainer",at=@At("RETURN"),cancellable=true)
    private static void veilmatics$lockedTippler(Level level,double x,double y,double z,CallbackInfoReturnable<Container> result){
        if(result.getReturnValue() instanceof MinecartChest car && RotaryTippler.held(car))result.setReturnValue(null);
    }
}
