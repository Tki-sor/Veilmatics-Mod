package io.github.tki_sor.veilmatics.client;

import com.mojang.realmsclient.gui.screens.RealmsNotificationsScreen;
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
    private static final Identifier SKY = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/foundry.png");
    private static final Identifier MARK = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/wordmark.png");
    private static final long START = Util.getMillis();

    public static FrontierTitle layout(TitleScreen title) {
        int w = title.width, h = title.height;
        boolean large = w >= 620 && h >= 360;
        int span = large ? 248 : 180;
        int step = large ? 34 : h >= 290 ? 26 : 21;
        int gap = large ? 12 : h >= 290 ? 8 : 4;
        int header = large ? 88 : h >= 290 ? 64 : 51;
        int height = header + 5 * step + 2 * gap + 20;
        int center = Math.clamp(w / 4, span / 2 + 16, span / 2 + Math.max(16, w / 10));
        return new FrontierTitle(center, Math.max(25, (h - height) / 2 + 5), span, header, step, gap);
    }

    void arrange(ScreenEvent.Init.Post event, Button create, Button workshop) {
        var title = event.getScreen();
        int iconsY = title.height / 4 + 120;
        var icons = new ArrayList<AbstractWidget>();
        AbstractWidget test = null;
        for (var child : event.getListenersList()) {
            if (!(child instanceof Button button)) continue;
            int dx = button.getX() - title.width / 2;
            if (button instanceof SpriteIconButton && button.getY() == iconsY
                    && button.getWidth() == 20 && dx >= -46 && dx <= 26) {
                icons.add(button);
            } else if (button.getY() == iconsY - 72 && dx == 102 && button.getWidth() == 20
                    && button.getMessage().getString().equals("TW")) {
                test = button;
            } else if (button.getMessage().getContents() instanceof TranslatableContents text) {
                switch (text.getKey()) {
                    case "menu.singleplayer" -> {
                        button.setMessage(Component.translatable("menu.veilmatics.saves"));
                        place(button, 1);
                        if (title.getFocused() == button) title.setFocused(create);
                    }
                    case "menu.multiplayer" -> place(button, 3);
                    case "menu.online" -> {
                        button.setMessage(Component.literal("Realms"));
                        place(button, 4);
                    }
                    case "menu.options" -> {
                        button.setMessage(Component.translatable("tabs.veilmatics.settings"));
                        place(button, 5);
                    }
                    case "menu.quit" -> place(button, 6);
                    case "title.credits" -> button.setTabOrderGroup(20);
                }
            }
        }
        if (test != null) icons.add(test);
        int stride = step >= 26 ? 32 : 27;
        int x = center - (icons.size() - 1) * stride / 2 - 10;
        int order = 7;
        for (var icon : icons) {
            icon.setPosition(x, top + header + 5 * step + 2 * gap);
            icon.setTabOrderGroup(order++);
            FrontierSkin.back(icon, FrontierTitle::tool);
            x += stride;
        }
        place(create, 0);
        place(workshop, 2);
        event.addListener(create);
        event.addListener(workshop);
    }

    private int pairWidth() {
        return step == 34 ? 106 : 78;
    }

    private void place(AbstractWidget button, int order) {
        int row = order < 3 ? order : (order - 3) / 2 + 3;
        int width = order < 3 ? span : pairWidth();
        int x = order < 3 ? center - span / 2 : order % 2 == 1 ? center - width - 2 : center + 2;
        int y = top + header + row * step + (row < 3 ? 0 : gap);
        button.setRectangle(width, step - 1, x, y);
        button.setTabOrderGroup(order);
        FrontierSkin.paint(button, this::choice);
    }

    // Vanilla anchors the four optional Realms status sprites to the stock 200-pixel button.
    public void notifications(GuiGraphicsExtractor g, RealmsNotificationsScreen screen) {
        int right = center + 2 + pairWidth() + 62;
        int y = top + header + step * 3 + gap + (step - 1) / 2 - 8;
        g.pose().pushMatrix();
        g.pose().translate(right - (screen.width / 2 + 97), y - (screen.height / 4 + 98));
        screen.extractRenderState(g);
        g.pose().popMatrix();
    }

    static void tool(GuiGraphicsExtractor g, AbstractWidget icon) {
        if (!icon.isActive() || !icon.isHighlighted()) return;
        int x = icon.getX(), y = icon.getBottom();
        g.fill(x + 3, y - 1, x + 17, y + 1, 0xffffa552);
    }

    private void choice(GuiGraphicsExtractor g, AbstractWidget button) {
        var mc = Minecraft.getInstance();
        var font = mc.font;
        int order = button.getTabOrderGroup();
        boolean primary = order == 0;
        boolean idle = primary && (mc.getLastInputType().isMouse()
                ? mc.gui.screen().getChildAt(g.mouseX(), g.mouseY()).isEmpty()
                : mc.gui.screen().getFocused() == null);
        boolean selected = button.isActive() && (button.isHighlighted() || idle);
        int color = !button.isActive() ? 0xff938f89 : selected ? 0xffffaf57
                : primary ? 0xffffd69d : order < 3 ? 0xfff7ebd1 : 0xffede2ce;
        var message = button.getMessage();
        int available = button.getWidth() - 22;
        int width = font.width(message);
        int mid = button.getY() + button.getHeight() / 2 + (FrontierSkin.pressed(button) ? 1 : 0);
        float scale = step == 34 ? (primary ? 2 : 1.5f) : 1;
        if (width * scale > available) scale = 1;
        int x = button.getX() + Math.max(16, (button.getWidth() - Math.round(width * scale)) / 2);
        if (selected) lantern(g, x - 16, mid - 8);
        if (width > available) {
            var output = g.textRendererForWidget(button, GuiGraphicsExtractor.HoveredTextEffects.NONE);
            output.acceptScrollingWithDefaultCenter(message, x, x + available, button.getY(), button.getBottom());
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
        int copper = 0xffc67b42, edge = 0xffffd38a, shade = 0xff6d3829;
        g.fill(x + 4, y, x + 7, y + 1, edge);
        g.fill(x + 3, y + 1, x + 4, y + 4, copper);
        g.fill(x + 7, y + 1, x + 8, y + 4, copper);
        g.fill(x + 2, y + 4, x + 9, y + 15, shade);
        g.fill(x + 3, y + 3, x + 8, y + 5, copper);
        g.fill(x + 1, y + 5, x + 10, y + 6, edge);
        g.fill(x + 1, y + 7, x + 2, y + 12, copper);
        g.fill(x + 9, y + 7, x + 10, y + 12, copper);
        g.fill(x + 3, y + 7, x + 8, y + 13, 0xffff802d);
        g.fill(x + 4, y + 8, x + 7, y + 13, 0xffffcd56);
        g.fill(x + 5, y + 9, x + 6, y + 12, 0xfffff8ce);
        g.fill(x + 1, y + 14, x + 10, y + 15, copper);
        g.fill(x + 2, y + 14, x + 5, y + 15, edge);
        g.fill(x + 2, y + 15, x + 9, y + 16, shade);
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
        int width = step == 34 ? 267 : 178;
        int height = step == 34 ? 36 : 24;
        g.blit(GuiPipeline.TEXTURED, MARK, center - width / 2, top, 0, 0, width, height, 178, 24, 178, 24);
        g.pose().pushMatrix();
        g.pose().translate(center, top + height + gap + 2);
        if (step == 34) g.pose().scale(1.5f);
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
