package io.github.tki_sor.veilmatics.client.mixin.jei;

import io.github.tki_sor.veilmatics.client.jei.ProcessJournal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.RecipeGuiLogic", remap = false)
abstract class RecipeJournalMixin {
    /// At this point JEI accepted the lookup and is about to rebuild the recipe layouts.
    @Inject(method = "setState", require = 0, at = @At(value = "INVOKE",
            target = "Lmezz/jei/gui/recipes/IRecipeLogicStateListener;onStateChange()V"))
    private void veilmatics$changeSheet(@Coerce Object state, boolean recordHistory, CallbackInfoReturnable<Boolean> cir) {
        ProcessJournal.turn(state);
    }

    @Inject(method = "clearHistory", at = @At("HEAD"), require = 0)
    private void veilmatics$closeJournal(CallbackInfo ci) {
        ProcessJournal.close();
    }
}
