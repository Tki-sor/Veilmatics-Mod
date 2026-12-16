package io.github.tki_sor.veilmatics.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/// An inset leaf on a K diagram. Only the printed area turns; controls, item
/// targets, machine diagrams and the chapter history stay in their places.
final class FieldbookLeaf extends Button.Plain {
    private static final int RAIL = 33;
    private int left, page, pages;
    private double wheel;
    private Lines lines;

    private record Lines(Component text, Component note, int width, int capacity,
                         List<FormattedCharSequence> first, List<FormattedCharSequence> second) {
        static Lines wrap(Font font, Component text, Component note, int width, int rows) {
            var first = font.split(text, width);
            List<FormattedCharSequence> second = note == null ? List.of() : font.split(note, width);
            if (first.size() + second.size() > rows) {
                int inner = width - RAIL - 5;
                first = font.split(text, inner);
                if (note != null) second = font.split(note, inner);
            }
            return new Lines(text, note, width, rows, first, second);
        }
    }

    FieldbookLeaf() {
        super(0, 0, RAIL, 20, Component.empty(), b -> ((FieldbookLeaf)b).next(), DEFAULT_NARRATION);
        setTabOrderGroup(1);
        reset();
    }

    void reset() {
        page = pages = 0;
        wheel = 0;
        lines = null;
        setVisible(false);
    }

    void print(GuiGraphicsExtractor g, Font font, int x, int y, int width, int height,
               Component text, int ink, Component note, int tint) {
        left = x;
        int rows = Math.max(1, height / 10);
        if (lines == null || lines.width != width || lines.capacity != rows
                || !lines.text.equals(text) || !java.util.Objects.equals(lines.note, note)) {
            lines = Lines.wrap(font, text, note, width, rows);
        }
        var first = lines.first;
        var second = lines.second;
        var slice = ReadingSpread.fit(rows, first.size(), second.size(), page);
        if (pages != slice.pages()) {
            pages = slice.pages();
            page = slice.index();
            setVisible(pages > 1);
            announce();
        }
        if (isVisible()) setRectangle(RAIL, height, x + width - RAIL, y);
        int gap = Math.min(3, height - 10 * (slice.end() - slice.start()));
        int top = y;
        for (int i = slice.start(); i < slice.end(); i++) {
            if (i == first.size() && i > slice.start()) top += gap;
            boolean upper = i < first.size();
            var line = upper ? first.get(i) : second.get(i - first.size());
            g.text(font, line, x, top, upper ? ink : tint, false);
            top += 10;
        }
    }

    private void announce() {
        if (pages > 1) setMessage(Component.translatable("book.pageIndicator", page + 1, pages));
    }

    boolean turn(int by) {
        if (!isVisible()) return false;
        int target = Math.clamp(page + by, 0, pages - 1);
        if (page == target) return false;
        page = target;
        announce();
        return true;
    }

    private void next() {
        if (!turn(1)) turn(-page);
    }

    @Override public void onPress(InputWithModifiers input) {
        if (!isVisible()) return;
        if (input instanceof MouseButtonEvent mouse) {
            turn(mouse.y() < getY() + getHeight()/2 ? -1 : 1);
        } else if (input.hasShiftDown()) {
            if (!turn(-1)) turn(pages);
        } else super.onPress(input);
    }

    /// A touchpad can send several fractions for a single detent.
    boolean scroll(double x, double y, double dy) {
        if (!isVisible() || dy == 0 || x < left || x >= getRight() || y < getY() || y >= getBottom()) return false;
        if (Math.signum(wheel) != Math.signum(dy)) wheel = 0;
        wheel += dy;
        if (Math.abs(wheel) >= 1) {
            turn(wheel > 0 ? -1 : 1);
            wheel = 0;
        }
        return true;
    }

    @Override protected void extractContents(GuiGraphicsExtractor g) {
        int x = getX(), y = getY(), edge = getRight(), end = getBottom(), mid = y + getHeight()/2;
        int joint = edge - 11;
        g.fill(x, y, joint, end, 0xff162d3a);
        g.fill(x, end - 1, x + (joint-x)*(page+1)/pages, end, 0xffcc8d59);
        var mc = Minecraft.getInstance();
        var counter = (page + 1) + "/" + pages;
        g.centeredText(mc.font, counter, (x + joint) / 2, mid - 4, 0xffffcf90);
        notch(g, joint, edge, y, mid, true, page > 0);
        notch(g, joint, edge, mid, end, false, page < pages-1);
        if (isFocused() && mc.getLastInputType().isKeyboard()) g.outline(x, y, getWidth(), getHeight(), 0xffecf5ff);
    }

    private void notch(GuiGraphicsExtractor g, int x, int edge, int y, int end, boolean up, boolean enabled) {
        boolean lit = enabled && isHovered() && g.mouseY() >= y && g.mouseY() < end;
        g.fill(x, y, edge, end, lit ? 0xff38616b : 0xff223e50);
        int v = (y + end) / 2;
        int color = !enabled ? 0xff537081 : lit ? 0xffffdc9b : 0xff71efce;
        for (int i = -2; i <= 2; i++) {
            int u = x + 5 + i, row = v + (up ? 1 : -1) * (Math.abs(i) - 1);
            g.fill(u, row, u + 1, row + 2, color);
        }
    }
}
