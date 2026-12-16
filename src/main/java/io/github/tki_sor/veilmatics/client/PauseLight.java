package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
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
    }
}
