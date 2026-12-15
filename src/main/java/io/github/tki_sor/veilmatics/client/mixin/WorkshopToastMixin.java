package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ToastManager.class)
abstract class WorkshopToastMixin {
    /// Keep new unlocks in the native queue (including deduplication and clear-on-logout).
    /// Error reports and third-party warnings must still be able to occupy the available slots.
    @ModifyArg(method = "update", index = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/Deque;removeIf(Ljava/util/function/Predicate;)Z"))
    private Predicate<? super Toast> veilmatics$afterWork(Predicate<? super Toast> start) {
        if (!(Minecraft.getInstance().gui.screen() instanceof WorkshopSurface)) return start;
        return toast -> !(toast instanceof RecipeToast || toast instanceof AdvancementToast
                || toast instanceof TutorialToast) && start.test(toast);
    }
}
