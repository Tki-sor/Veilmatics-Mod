package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/// Two engraved platform tickets. These are actual buttons: keyboard focus,
/// narration, high contrast and the cancel action stay with Minecraft.
final class FrontierWorkshops extends Screen {
    private static final Identifier TRIPS = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/yard_trips.png");
    private static final int PAPER = 0xffffedc4, COPPER = 0xfff4b064, TEAL = 0xff80ddc9;
    private static final int STRIP_WIDTH = 296, STRIP_HEIGHT = 60;
    private final Screen previous;
    private int top;

    FrontierWorkshops(Screen previous) {
        super(Component.translatable("demo.veilmatics.launch"));
        this.previous = previous;
    }

    @Override
    protected void init() {
        top = (height - 200) / 2;
        route(top + 30, true);
        route(top + 96, false);
        var back = addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose())
                .bounds((width - 96) / 2, top + 180, 96, 20).build());
        FrontierSkin.paint(back, FrontierSkin::link);
    }

    private void route(int y, boolean valley) {
        var name = text(valley, "title");
        var sign = addRenderableWidget(Button.builder(name, b -> DemoLaunch.launch(this, valley))
                .bounds((width - STRIP_WIDTH) / 2, y, STRIP_WIDTH, STRIP_HEIGHT).build());
        if (minecraft.options.highContrast().get()) {
            sign.setTooltip(Tooltip.create(text(valley, "out").copy().append("\n").append(text(valley, "in"))));
        }
        FrontierSkin.paint(sign, (g, button) -> ticket(g, button, valley));
    }

    private static Component text(boolean valley, String part) {
        return Component.translatable("demo.veilmatics." + (valley ? "valley." : "mill.") + part);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        FrontierSkin.background(g, width, height);
        int x = (width - STRIP_WIDTH) / 2;
        int w = font.width(title);
        int scale = w < 116 ? 2 : 1;
        int start = (width - w * scale) / 2;
        g.fill(x, top + 12, start - 10, top + 13, 0xffc88756);
        g.fill(width - start + 10, top + 12, width - x, top + 13, 0xffc88756);
        g.pose().pushMatrix();
        g.pose().translate(start, top + 12 - scale * 4);
        g.pose().scale(scale);
        g.text(font, title, 0, 0, PAPER, false);
        g.pose().popMatrix();
        g.centeredText(font, Component.translatable("demo.veilmatics.new"), width / 2, top + 165, PAPER);
    }

    private void ticket(GuiGraphicsExtractor g, AbstractWidget button, boolean valley) {
        int x = button.getX(), y = button.getY() + (FrontierSkin.pressed(button) ? 1 : 0);
        boolean lit = button.isHovered() || button.isFocused();
        int edge = valley ? COPPER : TEAL;
        g.fill(x, y + 2, x + STRIP_WIDTH, y + STRIP_HEIGHT + 2, 0x9a080e14);
        g.fill(x, y, x + STRIP_WIDTH, y + STRIP_HEIGHT, lit ? 0xff233942 : 0xff14242d);
        g.fill(x, y, x + STRIP_WIDTH, y + 1, lit ? edge : 0xff4d6062);
        g.fill(x, y + 59, x + STRIP_WIDTH, y + 60, lit ? edge : 0xff32464f);
        g.blit(GuiPipeline.TEXTURED, TRIPS, x + 3, y + 3, 0, valley ? 0 : 54, 120, 54, 120, 108);
        double seconds = Util.getMillis() * (.001 * Minecraft.getInstance().options.panoramaSpeed().get());
        if (valley) carrier(g, x + 3, y + 3, seconds);
        else paddles(g, x + 64, y + 36, seconds);
        if (!lit) g.fill(x + 3, y + 3, x + 123, y + 57, 0x32071421);
        for (int i = 4; i < 58; i += 5)
            g.fill(x + 126, y + i, x + 127, y + i + 2, 0xff5d6259);
        g.text(font, button.getMessage(), x + 134, y + 9, lit ? edge : PAPER, false);
        g.text(font, text(valley, "out"), x + 134, y + 26, 0xffc1d6d6, false);
        g.text(font, text(valley, "in"), x + 134, y + 40, 0xffc1d6d6, false);
        int tip = x + STRIP_WIDTH - (lit ? 6 : 9);
        for (int i = 0; i < 4; i++)
            g.fill(tip - i, y + 12 - i, tip + 1 - i, y + 14 + i, lit ? edge : 0xff8b9d97);
    }

    private static void carrier(GuiGraphicsExtractor g, int x, int y, double seconds) {
        double t = Math.clamp(.5 - .57 * Math.cos(seconds * .67), 0, 1);
        int sx = x + 19 + (int) Math.round(81 * t);
        int sy = y + (int) Math.round(21 - 12 * t + 10 * t * (1 - t));
        g.fill(sx - 2, sy - 1, sx + 3, sy + 1, 0xff0b1726);
        g.fill(sx, sy, sx + 1, sy + 5, 0xff0b1726);
        g.fill(sx - 4, sy + 4, sx + 5, sy + 11, 0xff0b1726);
        g.fill(sx - 3, sy + 5, sx + 4, sy + 9, 0xff9c543c);
        g.fill(sx - 3, sy + 5, sx + 4, sy + 7, PAPER);
        g.fill(sx, sy + 5, sx + 1, sy + 9, 0xff6b3940);
        g.fill(sx - 4, sy + 4, sx + 5, sy + 5, 0xffb5724b);
    }

    private static void paddles(GuiGraphicsExtractor g, int x, int y, double seconds) {
        for (int a = 0; a < 8; a++) {
            double angle = seconds * .51 + a * Math.PI / 4;
            double tx = Math.cos(angle), ty = Math.sin(angle);
            for (int r = 2; r <= 12; r++) {
                int px = x + (int) Math.round(r * tx), py = y + (int) Math.round(r * ty);
                int c = r == 12 ? COPPER : r == 9 ? 0xff123445 : 0xff865343;
                g.fill(px, py, px + (r < 10 ? 1 : 2), py + (r < 10 ? 1 : 2), c);
            }
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(previous);
    }
}
