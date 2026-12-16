package io.github.tki_sor.veilmatics.client.planner;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

/// One ink surface for all workshop sheets. Tools are native focusable controls,
/// but only show a keyline where there is something to edit.
abstract class WorkshopBoard extends Screen implements WorkshopSurface {
    static final int INK = 0xff0b141a, HULL = 0xff121d22, STEEL = 0xff233941, RIM = 0xff476069;
    static final int PAPER = 0xfff5e5be, MINT = 0xff63d9c0, AMBER = 0xfff2a854, WATER_BLUE = 0xff79c6f2;
    static final int SILVER = 0xffa4bdc2, RED = 0xffff896d;
    final Screen parent;
    int left, top, w, h, split;

    WorkshopBoard(Screen parent, String key) {
        super(msg(key));
        this.parent = parent;
    }

    static Component msg(String key, Object... args) {
        return Component.translatable("plan.veilmatics." + key, args);
    }

    static String tr(String key, Object... args) { return msg(key, args).getString(); }
    static String number(double value) { return EngineeringUnits.number(value); }
    static String fluid(double mb) { return (mb > 0 && mb < 1_000) ? number(mb) + " mB" : number(mb / 1_000) + " B"; }
    static int warning(boolean alert) { return alert ? RED : MINT; }
    static void display(Screen screen) { Minecraft.getInstance().gui.setScreen(screen); }

    @Override protected final void init() {
        w = Math.min(476, width - 12);
        h = Math.min(272, height - 12);
        left = (width - w) / 2;
        top = (height - h) / 2;
        split = w - Math.clamp(w / 3, 106, 154);
        button(5, 5, 19, 18, () -> "<", () -> tr("back"), this::onClose);
        arrange();
    }

    abstract void arrange();
    abstract void draw(GuiGraphicsExtractor g);

    @Override public final void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0x92101a20);
        g.fill(left + 2, top + 3, left + w + 2, top + h + 3, 0x75000000);
        fill(g, 0, 0, w, h, HULL);
        fill(g, 0, 0, w, 1, RIM);
        fill(g, 5, 26, split - 3, h - 24, INK);
        draw(g);
        super.extractRenderState(g);
    }

    @Override public void onClose() { display(parent); }
    @Override public boolean isPauseScreen() { return false; }

    final void fill(GuiGraphicsExtractor g, int x, int y, int x1, int y1, int color) {
        if (x1 > x && y1 > y) g.fill(left + x, top + y, left + x1, top + y1, color);
    }

    final void gauge(GuiGraphicsExtractor g, int x, int y, int width, double ratio, int ink) {
        int filled = (int) Math.round(Math.clamp(ratio, 0d, 1d) * width);
        fill(g, x, y, x + width, y + 2, STEEL);
        fill(g, x, y, x + filled, y + 2, ink);
    }

    final String fit(String value, int width) {
        return font.width(value) <= width ? value
                : font.plainSubstrByWidth(value, Math.max(0, width - font.width("…"))) + "…";
    }

    final void text(GuiGraphicsExtractor g, String value, int x, int y, int ink) {
        g.text(font, value, left + x, top + y, ink, false);
    }

    final void end(GuiGraphicsExtractor g, String value, int x, int y, int ink) {
        text(g, value, x - font.width(value), y, ink);
    }

    final void center(GuiGraphicsExtractor g, String value, int x, int y, int ink) {
        text(g, value, x - font.width(value) / 2, y, ink);
    }

    final void pair(GuiGraphicsExtractor g, String name, String number, int x, int y, int width, int ink) {
        text(g, fit(name, width - font.width(number) - 6), x, y, SILVER);
        end(g, number, x + width, y, ink);
    }

    final void icon(GuiGraphicsExtractor g, Item item, int x, int y) {
        g.item(item.getDefaultInstance(), left + x - 8, top + y - 8);
    }

    final boolean hovered(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        int mx = g.mouseX() - left, my = g.mouseY() - top;
        return x <= mx && mx < x + w && y <= my && my < y + h;
    }

    final void hint(GuiGraphicsExtractor g, int x, int y, int w, int h, String value) {
        if (!value.isEmpty() && hovered(g, x, y, w, h)) {
            var lines = font.split(Component.literal(value), Math.max(120, Math.min(width - 42, 208)));
            g.setTooltipForNextFrame(font, lines, g.mouseX(), g.mouseY());
        }
    }

    final EditBox field(int x, int y, int width, String key, String initial) {
        var box = new EditBox(font, width, 14, msg(key));
        box.setBordered(false);
        box.setPosition(left + x, top + y);
        box.setTextShadow(false);
        box.setTextColor(PAPER);
        box.setMaxLength(10);
        box.setValue(initial);
        return addRenderableWidget(box);
    }

    final Tool button(int x, int y, int width, int height, Supplier<String> label, Supplier<String> hint, Runnable run) {
        return addRenderableWidget(new Tool(x, y, width, height, label, hint, run));
    }

    final Tool tap(int x, int y, int width, int height, String key, Runnable run) {
        return button(x, y, width, height, () -> tr(key), () -> tr(key), run);
    }

    final Tool region(int x, int y, int width, int height, Supplier<String> tip, Runnable run) {
        return button(x, y, width, height, () -> "", tip, run);
    }

    final class Tool extends AbstractWidget {
        private final Supplier<String> label, tip;
        private final Runnable run;
        private Supplier<Boolean> selected = () -> false;

        Tool(int x, int y, int w, int h, Supplier<String> label, Supplier<String> tip, Runnable run) {
            super(left + x, top + y, w, h, Component.literal(tip.get()));
            this.label = label;
            this.tip = tip;
            this.run = run;
        }

        Tool when(Supplier<Boolean> selected) {
            this.selected = selected;
            return this;
        }

        @Override public void onClick(MouseButtonEvent event, boolean twice) { run.run(); }

        @Override public boolean keyPressed(KeyEvent key) {
            if (active && (key.isConfirmation() || key.key() == InputConstants.KEY_SPACE)) {
                run.run();
                return true;
            }
            return false;
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            setMessage(Component.literal(tip.get()));
            defaultButtonNarrationText(output);
        }

        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
            int x = getX() - left, y = getY() - top;
            boolean focus = isFocused() && minecraft.getLastInputType().isKeyboard();
            boolean activeInk = selected.get();
            boolean lit = isHovered() || focus;
            String line = label.get();
            if (lit && !line.isEmpty()) fill(g, x, y, x + width, y + height, STEEL);
            if (lit || activeInk)
                fill(g, x, y + height - 1, x + width, y + height, lit ? AMBER : MINT);
            if (!line.isEmpty())
                center(g, fit(line, width - 2), x + width / 2, y + (height - 8) / 2,
                        lit ? PAPER : activeInk ? MINT : SILVER);
            if (isHovered() && (line.isEmpty() || !tip.get().equals(line) || font.width(line) > width - 2))
                hint(g, x, y, width, height, tip.get());
        }
    }
}
