package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSpawn;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(IntegratedServer.class)
abstract class FrontierDistanceMixin {
    // The second maximum sets simulation distance. It is read again every tick.
    @Redirect(method = "tickServer", at = @At(value = "INVOKE", ordinal = 1, target = "Ljava/lang/Math;max(II)I"))
    private int veilmaticsInitialRange(int minimum, int configured) {
        return FrontierSpawn.loading((IntegratedServer) (Object) this) ? minimum : Math.max(minimum, configured);
    }
}
