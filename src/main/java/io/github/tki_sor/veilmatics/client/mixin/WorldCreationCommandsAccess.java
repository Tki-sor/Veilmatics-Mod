package io.github.tki_sor.veilmatics.client.mixin;

import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldCreationUiState.class)
public interface WorldCreationCommandsAccess {
    /// Null keeps the vanilla mode-dependent default.
    @Accessor("allowCommands")
    @Nullable Boolean veilmatics$explicitCommandsChoice();
}
