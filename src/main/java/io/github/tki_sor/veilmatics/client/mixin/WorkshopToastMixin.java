package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopNotices;
import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import java.util.BitSet;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ToastManager.class)
abstract class WorkshopToastMixin implements WorkshopNotices.Stack {
    @Shadow @Final private List<?> visibleToasts;
    @Shadow @Final private BitSet occupiedSlots;

    @Override
    public int veilmatics$ordinaryWidth() {
        int width = 0;
        for (int i = 0; i < visibleToasts.size(); i++) {
            if (!(visibleToasts.get(i) instanceof WorkshopNotices.Slot slot)) return 0;
            var toast = slot.getToast();
            if (!WorkshopNotices.ordinary(toast)) return 0;
            width = Math.max(width, toast.width());
        }
        return width;
    }

    @Override
    public int veilmatics$occupiedHeight() {
        return occupiedSlots.length() * 32;
    }

    /// Keep new unlocks in the native queue (including deduplication and clear-on-logout).
    /// Error reports and third-party warnings must still be able to occupy the available slots.
    @ModifyArg(method = "update", index = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/Deque;removeIf(Ljava/util/function/Predicate;)Z"))
    private Predicate<? super Toast> veilmatics$afterWork(Predicate<? super Toast> start) {
        if (!(Minecraft.getInstance().gui.screen() instanceof WorkshopSurface)) return start;
        return toast -> !WorkshopNotices.ordinary(toast) && start.test(toast);
    }
}
