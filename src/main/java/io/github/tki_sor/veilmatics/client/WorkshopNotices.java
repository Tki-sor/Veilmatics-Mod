package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactorySpace.Rect;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.util.Util;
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

    private static final Identifier BADGE = Identifier.fromNamespaceAndPath("veilmatics","workshop/effect");
    private static final Identifier BEACON = Identifier.fromNamespaceAndPath("veilmatics","workshop/effect_ambient");
    private static FactorySpace.Badges effects;
    private static @Nullable Rect last;
    private static int effectWidth, effectPadding;

    public static Identifier frame(Identifier original) {
        if (!original.getNamespace().equals("minecraft")) return original;
        return switch (original.getPath()) {
            case "hud/effect_background" -> BADGE;
            case "hud/effect_background_ambient" -> BEACON;
            default -> original;
        };
    }

    /// Don't call modded visibility handlers twice. If a provider hides an
    /// icon we'll reserve a little extra room rather than disturb its state.
    public static void beginEffects(GuiGraphicsExtractor g) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (mc.gui.screen() != null || mc.gui.hud.isHidden() || player == null) return;
        int good = 0, other = 0;
        for (var effect : player.getActiveEffects()) {
            if (!effect.showIcon()) continue;
            if (effect.getEffect().value().isBeneficial()) good++; else other++;
        }
        if (good + other == 0) return;
        effectWidth = g.guiWidth();
        effectPadding = mc.isDemo() ? 15 : 0;
        effects = FactorySpace.Badges.fit(effectWidth,WorkshopDock.visible(),
                FactoryLabels.jade(),last,effectPadding,good,other);
    }

    public static int badgeX(int x) {
        if (effects == null || x >= effectWidth) return x;
        return effects.x((effectWidth-x)/25 - 1);
    }

    public static int badgeY(int x, int y) {
        if (effects == null || x >= effectWidth) return y;
        return effects.y((effectWidth-x)/25 - 1, y < 27 + effectPadding);
    }

    static @Nullable Rect badges() { return effects == null ? null : effects.box(); }

    private static @Nullable Rect lane;
    private static int priorWidth;

    private WorkshopNotices() {}

    public static boolean ordinary(Toast toast) {
        return toast instanceof RecipeToast || toast instanceof AdvancementToast || toast instanceof TutorialToast;
    }

    private static @Nullable Supplier<@Nullable ScreenRectangle> ingredientShelf;

    /// Runtime binding keeps the vanilla-only client free of references to JEI.
    public static void shelf(@Nullable Supplier<@Nullable ScreenRectangle> bounds) {
        ingredientShelf = bounds;
    }

    /// Defer unlocks only over occupied space. In particular the creative tab
    /// pager sits ABOVE the inventory, while JEI can start at the top edge.
    /// Never defer actionable tutorial hints on vanilla menus, or mod warnings.
    public static boolean blocked(@Nullable Screen screen, Toast toast, int slot) {
        if (screen == null || !ordinary(toast)) return false;
        if (screen instanceof WorkshopSurface) return true;
        if (slot < 0 || toast instanceof TutorialToast) return false;
        int x = screen.width - toast.width(), y = slot * 32, bottom = y + toast.height();
        if (screen instanceof AbstractContainerScreen<?> panel) {
            boolean tabs = panel instanceof CreativeModeInventoryScreen;
            if (panel.getLeftPos() + panel.getImageWidth() + 4 > x
                    && panel.getTopPos() - (tabs ? 55 : 4) < bottom
                    && panel.getTopPos() + panel.getImageHeight() + (tabs ? 30 : 4) > y) return true;
        }
        var shelf = ingredientShelf == null ? null : ingredientShelf.get();
        return shelf != null && shelf.right() > x && shelf.top() < bottom && shelf.bottom() > y;
    }

    static void clear(@Nullable Rect prior, int width) {
        // Only geometry is carried for one extraction. Never an entity or a world target.
        last = priorWidth == width ? prior : null;
        priorWidth = width;
        lane = null;
        effects = null;
        if (!renderedTask) subject = 0;
        renderedTask = false;
    }

    static void begin(GuiGraphicsExtractor g, boolean workshop) {
        var mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.gui.hud.isHidden() || !(mc.gui.toastManager() instanceof Stack stack)) return;
        int high = stack.veilmatics$occupiedHeight();
        if (high <= 0) return;
        int span = stack.veilmatics$ordinaryWidth();
        if (span <= 0) return; // A warning or custom toast owns this stack.
        lane = place(g.guiWidth(), g.guiHeight(), span, high, workshop, false);
    }

    /// Check the next native slot before starting its animation. A queue
    /// entry still belongs to the game; no timer starts and no hint is lost.
    public static boolean mayStart(@Nullable Screen screen, Toast toast, int slot) {
        if (screen != null) return !blocked(screen, toast, slot);
        // Even on an unusually short display the front of the queue must drain.
        if (slot <= 0 || toast instanceof TutorialToast || !WorkshopDock.visible()) return true;
        var mc = Minecraft.getInstance();
        if (!(mc.gui.toastManager() instanceof Stack stack)) return true;
        int span = stack.veilmatics$ordinaryWidth();
        if (span <= 0) return true; // Non-standard stack: keep vanilla scheduling.
        int high = Math.max(stack.veilmatics$occupiedHeight(), 32 * (slot + toast.occcupiedSlotCount()));
        var screenSize = mc.getWindow();
        return place(screenSize.getGuiScaledWidth(), screenSize.getGuiScaledHeight(),
                Math.max(span, toast.width()), high, true, true) != null;
    }

    private static int band(boolean workshop) {
        var hud = Minecraft.getInstance().gui.hud;
        boolean pinned = workshop && CameraController.planning() && !ModulePlanner.active()
                && WorkshopPlan.anchorCount() > 0;
        return FactorySpace.noticeFloor(workshop, pinned, Math.max(hud.leftHeight,hud.rightHeight));
    }

    /// Measure from actual slots, never a suggested addition to the queue.
    /// Otherwise opening and folding the guide could chase each other.
    static int guideRoom(int width, int left) {
        var mc = Minecraft.getInstance();
        if (!(mc.gui.toastManager() instanceof Stack stack) || stack.veilmatics$occupiedHeight() == 0
                || stack.veilmatics$ordinaryWidth() <= 0) return Integer.MAX_VALUE;
        return mc.getWindow().getGuiScaledHeight() - band(WorkshopDock.visible())
                - FactoryLabels.header(width).guideY(left) - 2 - stack.veilmatics$occupiedHeight();
    }

    private static long entered;
    private static int subject;
    private static boolean renderedTask;

    /// Positive values identify fieldbook orders, negative ones tutorial steps.
    /// Changing an amount or moving an icon must not restart the paper fade.
    static void taskPaper(GuiGraphicsExtractor g, WorkshopDock.Button panel, int id, int tint) {
        long now = Util.getMillis();
        renderedTask = true;
        if (id != subject) {
            entered = now;
            subject = id;
        }
        int rgb = WorkshopTrim.PANEL;
        float opacity = WorkshopTrim.paperAlpha(now - entered, WorkshopMotion.reduced());
        int face = (rgb & 0xffffff) | (Math.round((rgb >>> 24) * opacity) << 24);
        WorkshopTrim.plate(g, panel, face, 0);
        g.fill(panel.x()+1, panel.y()+3, panel.x()+3, panel.y()+panel.h()-3, tint);
    }

    private static @Nullable Rect place(int w, int h, int span, int high, boolean workshop, boolean queued) {
        var header = FactoryLabels.header(w);
        int left = DemoQuest.left(w);
        var guide = left < w ? new Rect(left, header.guideY(left), w - left, DemoQuest.height(w)) : null;
        int band = band(workshop);
        var icons = badges();
        var box = FactorySpace.notifications(w, h, span, high, workshop, band, header.measured(), guide, icons);
        return queued && FactorySpace.waitForLane(box, header.measured(), guide, icons) ? null : box;
    }

    static int limit(int x, int y) {
        return lane != null && y + 18 > lane.y() - 2 && y < lane.bottom() + 2 ? Math.min(x, lane.x() - 3) : x;
    }

    static void reserve(FactorySpace space) {
        if (lane != null) space.reserve(lane);
        if (effects != null) space.reserve(effects.box());
    }

    public static int offset(Toast toast) {
        return lane != null && ordinary(toast) && Minecraft.getInstance().gui.screen() == null ? lane.y() : 0;
    }
}
