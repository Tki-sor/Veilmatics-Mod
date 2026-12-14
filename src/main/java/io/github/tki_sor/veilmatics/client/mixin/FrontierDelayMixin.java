package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.server.FrontierSession;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(Minecraft.class)
abstract class FrontierDelayMixin {
    // Only remove the cosmetic pause AFTER the player's section is compiled.
    @ModifyConstant(method = "doWorldLoad", constant = @Constant(longValue = 500L))
    private long veilmaticsCloseDelay(long delay, LevelStorageSource.LevelStorageAccess access,
            PackRepository packs, WorldStem stem, Optional<GameRules> rules, boolean fresh) {
        return fresh && FrontierSession.pending(stem.worldDataAndGenSettings().genSettings().options()) ? 0 : delay;
    }
}
