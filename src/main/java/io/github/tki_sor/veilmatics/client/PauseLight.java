package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ScaledWidgetSprites;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import org.jspecify.annotations.Nullable;

/// Paint the out-going menu without keeping a Screen, widget or action alive.
/// The real screen closes immediately: pause, mouse ownership and accessibility
/// focus always follow the game's normal transition, not this short afterimage.
@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class PauseLight {
    private static final MenuTravel travel = new MenuTravel();
    private static final List<Badge> badges = new ArrayList<>(2);
    private static @Nullable FrontierPause image;
    private static int chosen = -1;
    private static float light = 1;

    private PauseLight() {}

    public static void switching(@Nullable Screen previous, @Nullable Screen next) {
        if (!(next instanceof PauseScreen || previous instanceof PauseScreen || image != null)) return;
        long now = System.nanoTime();
        var mc = Minecraft.getInstance();
        boolean immediate = mc.isDemo() || mc.options.highContrast().get() || WorkshopMotion.reduced();
        if (next instanceof PauseScreen pause && pause.showsPauseMenu()) {
            // Settings → pause is already a menu; only world → pause raises the lamp.
            travel.aim(true, now, previous != null || immediate);
            chosen = -1;
            image = null;
        } else {
            travel.aim(false, now, immediate || next != null || image == null);
            if (!travel.leaving(now)) image = null;
        }
    }

    static void remember(FrontierPause sheet) {
        image = sheet;
        badges.clear();
        chosen = -1;
    }

    static void select(int y) { chosen = y; }
    static float light() { return light; }

    public static void shade(GuiGraphicsExtractor g, Screen screen) {
        light = WorkshopMotion.reduced() || !FrontierSkin.controls() ? 1 : travel.light(System.nanoTime());
        shade(g, screen.width, screen.height);
    }

    private static void shade(GuiGraphicsExtractor g, int width, int height) {
        g.fill(0, 0, width, height, MenuTravel.ink(0x941b1414, light));
    }

    /// Runs ahead of both the workshop pointer and vanilla mouse dispatch.
    public static boolean covers(Minecraft mc) {
        return image != null && mc.gui.screen() == null && mc.gui.overlay() == null
                && mc.level != null && travel.leaving(System.nanoTime());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterglow(RenderHudEvent.Post event) {
        if (image == null) return;
        var mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) return;
        long now = System.nanoTime();
        var w = mc.getWindow();
        if (!travel.leaving(now) || mc.gui.overlay() != null || mc.level == null
                || w.getGuiScaledWidth() != image.width() || w.getGuiScaledHeight() != image.height()) {
            image = null;
            return;
        }
        light = travel.light(now);
        var g = event.getGuiGraphics();
        g.nextStratum();
        shade(g, image.width(), image.height());
        image.afterglow(g, chosen);
        for (var badge : badges) badge.draw(g);
    }

    /// The menu's small social/contact tools use the actual themed sprite, not
    /// a guessed filename. Save only its resolved art and layout for the exit.
    public static boolean badge(ScaledWidgetSprites parts, AbstractWidget button, GuiGraphicsExtractor g) {
        if (image == null || !(Minecraft.getInstance().gui.screen() instanceof PauseScreen)
                || !FrontierSkin.controls()) return false;
        boolean hot = button.isHighlighted();
        var badge = new Badge(parts.sprites().get(button.isActive(), hot),
                button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2,
                parts.width(), parts.height(), button.getBottom(), button.getAlpha(), hot && button.isActive());
        // The loader aligns its artwork one pixel above the widget's
        // centre. Retain that offset after its local pose has been popped.
        int dx = Math.round(g.pose().m20());
        int dy = Math.round(g.pose().m21());
        badges.add(dx == 0 && dy == 0 ? badge : badge.offset(dx, dy));
        badge.draw(g);
        return true;
    }

    private record Badge(Identifier sprite, int x, int y, int w, int h, int bottom, float alpha, boolean hot) {
        Badge offset(int dx, int dy) {
            return new Badge(sprite, x + dx, y + dy, w, h, bottom + dy, alpha, hot);
        }

        void draw(GuiGraphicsExtractor g) {
            int lift = MenuTravel.lift(light);
            if (hot) g.fill(x - 7, bottom - 1 + lift, x + 7, bottom + 1 + lift, MenuTravel.ink(0xffffa552, light));
            g.blitSprite(GuiPipeline.TEXTURED, sprite, x - w / 2, y - h / 2 + lift, w, h, alpha * light);
        }
    }
}
