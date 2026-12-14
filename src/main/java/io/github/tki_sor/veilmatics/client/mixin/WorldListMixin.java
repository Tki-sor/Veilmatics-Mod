package io.github.tki_sor.veilmatics.client.mixin;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldSelectionList.class)
abstract class WorldListMixin {
    @Shadow @Final private WorldSelectionList.EntryType entryType;
    @Shadow private List<LevelSummary> currentlyDisplayedLevels;
    @Shadow private void fillLevels(String filter, List<LevelSummary> levels) { throw new AssertionError(); }

    // Empty saves must stay navigable when cancelling the creation form.
    @Inject(method = "handleNewLevels", at = @At("HEAD"), cancellable = true)
    private void veilmatics$empty(List<LevelSummary> levels, CallbackInfo ci) {
        if (levels != null && levels.isEmpty() && entryType == WorldSelectionList.EntryType.SINGLEPLAYER
                && !Minecraft.getInstance().isDemo()) {
            fillLevels("", levels);
            currentlyDisplayedLevels = levels;
            ci.cancel();
        }
    }
}
