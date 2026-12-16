package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactorySpace.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import org.jspecify.annotations.Nullable;

/// Only reposition the native unlocks. Never adjust the player's Jade settings,
/// hide warnings, take a slot, advance a timer or move a clickable control.
public final class WorkshopNotices {
    public interface Stack {
        int veilmatics$ordinaryWidth();
        int veilmatics$occupiedHeight();
    }

    public interface Slot {
        Toast getToast();
    }

    private static @Nullable Rect lane;

    private WorkshopNotices() {}

    public static boolean ordinary(Toast toast) {
        return toast instanceof RecipeToast || toast instanceof AdvancementToast || toast instanceof TutorialToast;
    }

    static void clear() {
        lane = null;
    }

    static void begin(GuiGraphicsExtractor g, boolean workshop) {
        var mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.gui.hud.isHidden() || !(mc.gui.toastManager() instanceof Stack stack)) return;
        int high = stack.veilmatics$occupiedHeight();
        if (high <= 0) return;
        int span = stack.veilmatics$ordinaryWidth();
        if (span <= 0) return; // A warning or custom toast owns this stack.
        int w = g.guiWidth(), h = g.guiHeight();
        var header = FactoryLabels.header(w);
        int left = DemoQuest.left(w);
        var guide = left < w ? new Rect(left, header.guideY(left), w - left, DemoQuest.height(w)) : null;
        boolean rail = workshop && CameraController.planning() && !ModulePlanner.active();
        int band = rail && high + 90 <= h ? 90 : 51;
        lane = FactorySpace.notifications(w, h, span, high, workshop, band, header.measured(), guide);
    }

    static int limit(int x, int y) {
        return lane != null && y + 18 > lane.y() - 2 && y < lane.bottom() + 2 ? Math.min(x, lane.x() - 3) : x;
    }

    static void reserve(FactorySpace space) {
        if (lane != null) space.reserve(lane);
    }

    public static int offset(Toast toast) {
        return lane != null && ordinary(toast) && Minecraft.getInstance().gui.screen() == null ? lane.y() : 0;
    }
}
