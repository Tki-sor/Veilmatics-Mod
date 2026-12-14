package io.github.tki_sor.veilmatics.client;

import java.util.function.BiConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.fml.ModList;

public final class FrontierSkin {
    static final String VERSION = "Veilmatics " + ModList.get().getModContainerById("veilmatics")
            .map(mod -> mod.getModInfo().getVersion().toString()).orElse("") + "  /  " + SharedConstants.getCurrentVersion().name();

    private FrontierSkin() {}

    public static boolean themed(Screen screen) {
        if (screen == null || Minecraft.getInstance().isDemo()) return false;
        String type = screen.getClass().getName();
        return screen instanceof TitleScreen || screen instanceof PauseScreen
                || PeripheralSkin.themed(screen)
                || type.startsWith("net.minecraft.client.gui.screens.options.")
                || type.startsWith("net.minecraft.client.gui.screens.worldselection.")
                || type.startsWith("net.minecraft.client.gui.screens.packs.")
                || type.startsWith("net.minecraft.client.gui.screens.multiplayer.")
                || type.startsWith("io.github.tki_sor.veilmatics.client.Frontier");
    }

    public static boolean controls() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        // The in-world journal keeps its own backdrop and shares the menu controls.
        return !mc.options.highContrast().get() && (themed(screen)
                || screen != null && screen.getClass().getName().startsWith("io.github.tki_sor.veilmatics.client.Fieldbook$"));
    }

    public static void skyline(GuiGraphicsExtractor g, int w, int h) {
        FrontierTitle.skyline(g, w, h);
    }

    public static void background(GuiGraphicsExtractor g, int w, int h) {
        skyline(g, w, h);
        g.fillGradient(0, 0, w, h, 0xb31b1619, 0xc9110e10);
    }

    // Store the override on the original button. Its lifecycle, focus path, action,
    // narration and tooltip all remain with the screen that created it.
    public interface Background {
        void veilmatics$back(BiConsumer<GuiGraphicsExtractor, AbstractWidget> painter);
    }

    public interface Paintable {
        void veilmatics$paint(BiConsumer<GuiGraphicsExtractor, AbstractWidget> painter);
        boolean veilmatics$keyDown();
    }

    public static void paint(AbstractWidget widget, BiConsumer<GuiGraphicsExtractor, AbstractWidget> painter) {
        if (widget instanceof Paintable button) button.veilmatics$paint(painter);
    }

    public static void back(AbstractWidget widget, BiConsumer<GuiGraphicsExtractor, AbstractWidget> painter) {
        if (widget instanceof Background target) target.veilmatics$back(painter);
    }

    public static boolean pressed(AbstractWidget widget) {
        if (!widget.isActive()) return false;
        if (widget instanceof Paintable button && button.veilmatics$keyDown()) return true;
        Screen screen = Minecraft.getInstance().gui.screen();
        return screen != null && screen.isDragging() && widget.isFocused() && widget.isHovered();
    }

    public static void primary(GuiGraphicsExtractor g, AbstractWidget widget) {
        FrontierControls.action(g, widget, true);
    }

    public static void link(GuiGraphicsExtractor g, AbstractWidget widget) {
        FrontierControls.link(g, widget);
    }

    public static boolean controls(AbstractWidget widget) {
        if (!controls() || widget.getAlpha() < 1.0F) return false;
        String type = widget.getClass().getName();
        return type.startsWith("net.minecraft.client.") || type.startsWith("io.github.tki_sor.veilmatics.client.");
    }
}
