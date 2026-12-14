package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSpawn;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(targets = "net.minecraft.server.network.config.PrepareSpawnTask$Preparing")
abstract class FrontierPreparingMixin {
    @Shadow @Final private ServerLevel spawnLevel;

    @ModifyConstant(method = {"lambda$tick$0"}, constant = @Constant(intValue = 3))
    private int veilmaticsSpawnRadius(int vanilla) {
        return FrontierSpawn.radius(spawnLevel, vanilla);
    }
}
