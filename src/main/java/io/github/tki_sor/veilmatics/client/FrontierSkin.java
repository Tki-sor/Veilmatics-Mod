package io.github.tki_sor.veilmatics.client;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.neoforged.fml.ModList;

public final class FrontierSkin {
    private static final Identifier SKY = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/foundry.png");

    private static final Identifier MARK = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/wordmark.png");
    private static final String VERSION = "Veilmatics " + ModList.get().getModContainerById("veilmatics")
            .map(mod -> mod.getModInfo().getVersion().toString()).orElse("") + "  /  " + SharedConstants.getCurrentVersion().name();

    private FrontierSkin() {}

    static int left(int width) { return Math.min(width / 10, Math.max(10, (width - 280) / 2)); }
    static int spacing(int height) { return height < 280 ? 22 : 26; }
    static int top(int height) { return Math.min(height - 5 * spacing(height) - 38, height / 2 - 40); }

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

    private static void skyline(GuiGraphicsExtractor g, int w, int h) {
        int width = Math.max(w, (h * 16 + 8) / 9);
        int height = Math.max(h, (w * 9 + 15) / 16);
        int offset = w < 385 ? (w - width) / 3 : (w - width) * 2 / 3;
        g.blit(GuiPipeline.TEXTURED, SKY, offset, (h - height) / 4,
                0, 0, width, height, 800, 450, 800, 450);
    }

    public static void background(GuiGraphicsExtractor g, int w, int h) {
        skyline(g, w, h);
        g.fill(0, 0, w, h, 0xbc04121c);
    }

    public static void cover(GuiGraphicsExtractor g, int w, int h) {
        skyline(g, w, h);
        var font = Minecraft.getInstance().font;
        int x = left(w), y = top(h);
        // A few rising embers. Panorama speed zero keeps the entire cover still.
        double speed = Minecraft.getInstance().options.panoramaSpeed().get();
        long tick = (long) (Util.getMillis() * speed / 70);
        for (int i = 0; i < 12; i++) {
            int age = (int) ((tick + i * 53) % 128);
            int px = w / 2 + i * 37 * w / 1000 + age / 8;
            int py = h * (224 - age) / 256;
            int alpha = Math.min(210, Math.min(age, 128 - age) * 9);
            g.fill(px, py, px + 1, py + 2, (alpha << 24) | 0xffc277);
        }
        int lift = h >= 280 ? 10 : 0;
        g.blit(GuiPipeline.TEXTURED, MARK, x + 1, y - 47 - lift, 0, 0, 178, 24, 178, 24);
        int mid = y - 14 - lift / 2;
        g.fill(x, mid, x + 64, mid + 1, 0xffa07545);
        g.fill(x + 116, mid, x + 180, mid + 1, 0xffa07545);
        g.fill(x + 64, mid - 1, x + 67, mid + 2, 0xffffcf8c);
        g.fill(x + 113, mid - 1, x + 116, mid + 2, 0xffffcf8c);
        g.centeredText(font, "虚   境", x + 90, mid - 4, 0xffffce82);
        if (w >= 420) g.text(font, VERSION, 5, h - 11, 0xff8eb1b4);
    }

    public static void plate(GuiGraphicsExtractor g, AbstractWidget widget) {
        int x = widget.getX(), y = widget.getY(), w = widget.getWidth(), h = widget.getHeight();
        boolean hot = widget.active && widget.isHighlighted();
        Screen screen = Minecraft.getInstance().gui.screen();
        boolean primary = (screen instanceof TitleScreen || screen instanceof SelectWorldScreen)
                && widget.getMessage().getContents() instanceof TranslatableContents label
                && label.getKey().equals("selectWorld.create");
        primary |= screen instanceof PauseScreen && widget.getMessage().getContents() instanceof TranslatableContents option
                && option.getKey().equals("tabs.veilmatics.settings");
        int trim = !widget.active ? 0xff30424a : hot ? 0xffffe49d : primary ? 0xffeab777 : 0xff40717a;
        int face = !widget.active ? 0xff101c26 : hot ? 0xff256061 : primary ? 0xff754229 : 0xf511303d;
        g.fill(x, y, x + w, y + h, trim);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
        g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, 0x70030e19);
        if (w > 48 && widget.active) {
            g.fill(x + 2, y + 3, x + 3, y + h - 3, hot || primary ? 0xffffdd94 : 0xff65b7ac);
        }
    }
}
