package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.server.FrontierSession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.PlayerSpawnFinder;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PlayerSpawnFinder.class)
abstract class FrontierLandingMixin {
    // The industrial camp already has a seed-selected, clear centre. Only the
    // initial login targets it directly. Vanilla still checks the actual blocks.
    @ModifyArg(method = "findSpawn", index = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/PlayerSpawnFinder;<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;I)V"))
    private static int veilmaticsCampCenter(ServerLevel level, BlockPos suggestion, int radius) {
        return FrontierSession.industrial(level.getServer()) ? 0 : radius;
    }
}
