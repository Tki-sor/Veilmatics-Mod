package io.github.tki_sor.veilmatics.client;

import java.time.Duration;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** The title is still Minecraft's own screen. Only the two world creation paths are new buttons. */
public record FrontierTitle(int center, int top, int span, int header, int step, int gap) {
    private static final int MAIN_ROWS = 4;
    private static final int MIN_MAIN_WIDTH = 164;
    private static final int MIN_FOOTER_WIDTH = 74;
    private static final int MARK_WIDTH = 140;
    private static final int MARK_HEIGHT = 19;
    private static final int MARK_SOURCE_WIDTH = 178;
    private static final int MARK_SOURCE_HEIGHT = 24;
    private static final Identifier SKY = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/foundry.png");
    private static final Identifier MARK = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/wordmark.png");
    private static final long START = Util.getMillis();

    public static FrontierTitle layout(TitleScreen title) {
        int w = title.width, h = title.height;
        boolean large = w >= 620 && h >= 360;
        int span = large ? 192 : MIN_MAIN_WIDTH;
        int step = large ? 26 : h >= 290 ? 23 : 20;
        int gap = large ? 10 : h >= 290 ? 7 : 5;
        int header = large ? 70 : h >= 290 ? 58 : 50;
        int height = header + (MAIN_ROWS + 1) * step + 2 * gap + 20;
        int center = Math.clamp(w / 4, span / 2 + 16, span / 2 + Math.max(16, w / 10));
        return new FrontierTitle(center, Math.max(25, (h - height) / 2 + 5), span, header, step, gap);
    }

    void arrange(ScreenEvent.Init.Post event, Button create, Button workshop) {
        var title = event.getScreen();
        int iconsY = title.height / 4 + 120;
        var icons = new ArrayList<AbstractWidget>();
        for (var child : event.getListenersList()) {
            if (!(child instanceof Button button)
                    || !(button.getMessage().getContents() instanceof TranslatableContents text)) continue;
            int dx = button.getX() - title.width / 2;
            switch (text.getKey()) {
                case "fml.menu.mods", "gui.friends.open", "options.accessibility" -> {
                    if (button instanceof SpriteIconButton && button.getY() == iconsY
                            && button.getWidth() == 20 && dx >= -46 && dx <= 26) icons.add(button);
                }
                case "menu.singleplayer" -> {
                    button.setMessage(Component.translatable("menu.veilmatics.saves"));
                    place(button, 1);
                    if (title.getFocused() == button && Minecraft.getInstance().getLastInputType().isKeyboard())
                        title.setFocused(create);
                }
                case "menu.multiplayer" -> place(button, 3);
                case "menu.options" -> {
                    button.setMessage(Component.translatable("tabs.veilmatics.settings"));
                    place(button, MAIN_ROWS);
                }
                case "menu.quit" -> place(button, MAIN_ROWS + 1);
                case "title.credits" -> button.setTabOrderGroup(20);
            }
        }
        int stride = step >= 23 ? 30 : 27;
        int x = center - (icons.size() - 1) * stride / 2 - 10;
        int order = MAIN_ROWS + 2;
        for (var icon : icons) {
            icon.setPosition(x, top + header + (MAIN_ROWS + 1) * step + 2 * gap);
            icon.setTabOrderGroup(order++);
            FrontierSkin.back(icon, FrontierTitle::tool);
            x += stride;
        }
        place(create, 0);
        place(workshop, 2);
        // Let the next row stay visible while passing over the workshop.
        workshop.setTooltipDelay(Duration.ofMillis(550));
        event.addListener(create);
        event.addListener(workshop);
    }

    private void place(AbstractWidget button, int order) {
        boolean main = order < MAIN_ROWS;
        int width = main ? span : step == 26 ? 88 : MIN_FOOTER_WIDTH;
        int x = main ? center - span / 2 : order == MAIN_ROWS ? center - width - 2 : center + 2;
        int y = top + header + (main ? order * step : MAIN_ROWS * step + gap);
        button.setRectangle(width, step - 1, x, y);
        button.setTabOrderGroup(order);
        FrontierSkin.paint(button, this::choice);
    }

    /// One owner for the whole menu. A gap is a real target (nothing),
    /// not a request to fall back to the first row. Query the same native
    /// topmost child as mouseClicked; narration and Tab keep their own path.
    static boolean lit(GuiGraphicsExtractor g, AbstractWidget button) {
        var mc = Minecraft.getInstance();
        if (!button.isActive() || !button.isVisible() || !mc.isWindowActive() || mc.gui.overlay() != null) return false;
        if (!(mc.gui.screen() instanceof TitleScreen title)) return button.isHighlighted();
        var input = mc.getLastInputType();
        if (!input.isMouse()) return input.isKeyboard() && title.getFocused() == button;
        int x = g.mouseX(), y = g.mouseY();
        return x >= 0 && y >= 0 && x < title.width && y < title.height
                && g.containsPointInScissor(x, y) && title.getChildAt(x, y).orElse(null) == button;
    }

    static void tool(GuiGraphicsExtractor g, AbstractWidget icon) {
        // Keep the exact original glyph, narration, focus path and hit box.
        var rim = lit(g, icon) ? WorkshopFinish.TOOL_ACTIVE : WorkshopFinish.TOOL;
        g.blitSprite(GuiPipeline.TEXTURED, rim, icon.getX(), icon.getY(), icon.getWidth(), icon.getHeight());
    }

    private void choice(GuiGraphicsExtractor g, AbstractWidget button) {
        var mc = Minecraft.getInstance();
        var font = mc.font;
        int order = button.getTabOrderGroup();
        boolean selected = lit(g, button);
        int color = !button.isActive() ? 0xff938f89 : selected ? 0xffffaf57
                : order < MAIN_ROWS ? 0xfff7ebd1 : 0xffede2ce;
        var message = button.getMessage();
        int width = font.width(message);
        int mid = button.getY() + button.getHeight() / 2 + (selected && FrontierSkin.pressed(button) ? 1 : 0);
        boolean main = order < MAIN_ROWS;
        float scale = main ? 1.1f : 1;
        // A long translation uses the same native scrolling label in both layouts.
        boolean scroll = width * scale > (main ? MIN_MAIN_WIDTH : MIN_FOOTER_WIDTH) - 22;
        int left = button.getX() + 16;
        int x = scroll ? left : Math.max(left, button.getX() + (button.getWidth() - Math.round(width * scale)) / 2);
        if (selected) lantern(g, x - 13, mid - 6);
        if (scroll) {
            var output = g.textRendererForWidget(button, GuiGraphicsExtractor.HoveredTextEffects.NONE);
            output.acceptScrollingWithDefaultCenter(message, left, button.getX() + button.getWidth() - 6, button.getY(), button.getBottom());
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x, mid - Math.round(4 * scale));
        g.pose().scale(scale);
        g.text(font, message, 0, 0, color);
        g.pose().popMatrix();
    }

    /** A brass pit lamp. The narrow dark bars belong to the cage, the bright wick stays inside the glass. */
    private static void lantern(GuiGraphicsExtractor g, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.75f);
        int copper = 0xffc67b42, edge = 0xffffd38a, shade = 0xff6d3829;
        g.fill(4, 0, 7, 1, edge);
        g.fill(3, 1, 4, 4, copper);
        g.fill(7, 1, 8, 4, copper);
        g.fill(2, 4, 9, 15, shade);
        g.fill(3, 3, 8, 5, copper);
        g.fill(1, 5, 10, 6, edge);
        g.fill(1, 7, 2, 12, copper);
        g.fill(9, 7, 10, 12, copper);
        g.fill(3, 7, 8, 13, 0xffff802d);
        g.fill(4, 8, 7, 13, 0xffffcd56);
        g.fill(5, 9, 6, 12, 0xfffff8ce);
        g.fill(1, 14, 10, 15, copper);
        g.fill(2, 14, 5, 15, edge);
        g.fill(2, 15, 9, 16, shade);
        g.pose().popMatrix();
    }

    public void draw(GuiGraphicsExtractor g, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        double time = (Util.getMillis() - START) * mc.options.panoramaSpeed().get() / 1000;
        skyline(g, w, h, time, center + span / 2);
        // Narrow crops bring the factory windows directly behind the tools.
        if (w * 2 < h * 3 || w < 500) {
            g.pose().pushMatrix();
            g.pose().translate(0, h);
            g.pose().rotate((float) (-Math.PI / 2));
            g.fill(0, 0, h, center, 0x94050d17);
            g.fillGradient(0, center, h, center + span * 2 / 3, 0x94050d17, 0x00050d17);
            g.pose().popMatrix();
        }
        g.blit(GuiPipeline.TEXTURED, MARK, center - MARK_WIDTH / 2, top, 0, 0,
                MARK_WIDTH, MARK_HEIGHT, MARK_SOURCE_WIDTH, MARK_SOURCE_HEIGHT, MARK_SOURCE_WIDTH, MARK_SOURCE_HEIGHT);
        g.pose().pushMatrix();
        g.pose().translate(center, top + MARK_HEIGHT + gap + 2);
        g.pose().scale(1.1f);
        g.centeredText(mc.font, "虚    境", 0, 0, 0xffffc387);
        g.pose().popMatrix();
        if (w >= 420) g.text(mc.font, FrontierSkin.VERSION, 5, h - 11, 0xffbbb7ae);
    }

    static void skyline(GuiGraphicsExtractor g, int w, int h) {
        skyline(g, w, h, -1, 0);
    }

    private static void skyline(GuiGraphicsExtractor g, int w, int h, double time, int menuRight) {
        int width = Math.max(w, (h * 16 + 8) / 9);
        int height = Math.max(h, (w * 9 + 15) / 16);
        // Keep the moon clear of the title on 4:3 and tall windows.
        int left = Math.min(0, w * 4 / 5 - width * 66 / 100);
        g.pose().pushMatrix();
        g.pose().translate(left, (h - height) / 4);
        g.pose().scale(width / 800f, height / 450f);
        g.blit(GuiPipeline.TEXTURED, SKY, 0, 0, 0, 0, 800, 450, 800, 450);
        if (time >= 0) {
            cableCar(g, time, (menuRight - left) * 800 / width + 10);
            int light = (int) (54 + 38 * Math.sin(time * 1.4));
            for (int x = 599; x <= 611; x += 6) {
                g.fill(x, 109, x + 3, 111, light << 24 | 0xffeba4);
                g.fill(x, 112, x + 3, 115, light << 24 | 0xffeba4);
            }
        }
        g.pose().popMatrix();
    }

    // The lower cable in foundry.png is a parabola with its lowest point at (434, 222).
    private static void cableCar(GuiGraphicsExtractor g, double time, int edge) {
        // On a narrow crop let the car recede into the dusk before reaching the labels.
        int dusk = Math.max(272, edge);
        double distance = (579 - dusk + 36) * 0.5;
        int x = (int) Math.round(579 - distance * (1 - Math.sin(time * 0.105)));
        int y = 222 - Math.round((x - 434) * (x - 434) / 390f);
        int alpha = Math.clamp((x - dusk) * 5, 0, 255) << 24;
        if (alpha == 0) return;
        int iron = alpha | 0x06121e;
        g.fill(x - 2, y - 2, x + 3, y + 3, iron);
        g.fill(x - 1, y + 2, x + 2, y + 11, iron);
        g.fill(x - 6, y + 9, x + 7, y + 22, iron);
        g.fill(x - 9, y + 10, x + 10, y + 12, iron);
        g.fill(x - 8, y + 11, x + 9, y + 21, iron);
        g.fill(x - 6, y + 13, x - 3, y + 17, alpha | 0xffe49a);
        g.fill(x - 2, y + 13, x + 1, y + 17, alpha | 0xe99856);
        g.fill(x + 2, y + 13, x + 4, y + 17, alpha | 0xffe49a);
        g.fill(x + 5, y + 13, x + 7, y + 17, alpha | 0xc26d40);
        g.fill(x - 7, y + 18, x + 8, y + 19, alpha | 0x874834);
    }
}
