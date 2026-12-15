package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/// Drawing only: advance the belts and pipe charges from the same clock as the machine.
public final class Transmission {
    private static final Identifier SHEET = ProcessArt.texture("transmission");

    private Transmission() {}

    public static void belt(GuiGraphicsExtractor g, int x, int y, int width, int frame, boolean fast) {
        int v = fast ? 88 + Math.floorMod(frame, 4) * 8 : 24 + Math.floorMod(frame, 8) * 8;
        for (int i = 0; i < width; i += 192) part(g, x + i, y, 0, v, Math.min(width - i, 192), 8);
    }

    public static void collar(GuiGraphicsExtractor g, int x, int y) {
        part(g, x - 3, y - 5, 192, 0, 7, 11);
    }

    public static void joint(GuiGraphicsExtractor g, int x, int y) {
        part(g, x - 5, y - 5, 212, 0, 11, 11);
    }

    /// Coordinates run along one pipe. A bend clips a single travelling charge on both legs.
    public record Charge(int tail, int head) {
        public static final Charge EMPTY = new Charge(0, 0);

        public static Charge through(double phase, int distance, int length) {
            int front = (int) Math.round((distance + length) * Math.clamp(phase, 0, 1));
            return new Charge(front - length, front);
        }

        public int start(int offset, int length) { return Math.clamp(tail - offset, 0, length); }
        public int end(int offset, int length) { return Math.clamp(head - offset, 0, length); }
        public int passed(int offset) { return Math.clamp(head - offset, 0, head - tail); }

        public void across(GuiGraphicsExtractor g, int x, int y, int width, int offset) {
            across(g, x, y, width, offset, false);
        }

        public void across(GuiGraphicsExtractor g, int x, int y, int width, int offset, boolean molten) {
            int a = start(offset, width), b = end(offset, width);
            part(g, x, y - 3, 0, 0, width, 7);
            if (b > a) {
                part(g, x + a, y - 3, offset + a - tail, molten ? 120 : 16, b - a, 7);
                if (b - a >= 3 && b < width) part(g, x + b - 3, y - 2, molten ? 240 : 224, 0, 3, 5);
            }
            part(g, x, y - 3, 0, 8, width, 7);
        }

        public void vertical(GuiGraphicsExtractor g, int x, int fromY, int toY, int offset) {
            int top = Math.min(fromY, toY), height = Math.abs(toY - fromY);
            int a = start(offset, height), b = end(offset, height);
            boolean rising = fromY > toY;
            part(g, x - 3, top, 192, 32, 7, height);
            if (b > a) {
                int y = rising ? fromY - b : fromY + a;
                int crop = rising ? head - offset - b : offset + a - tail;
                part(g, x - 3, y, 208, 32 + crop, 7, b - a);
                if (b - a >= 3 && b < height)
                    part(g, x - 2, rising ? y : fromY + b - 3, rising ? 228 : 234, 0, 5, 3);
            }
            part(g, x - 3, top, 200, 32, 7, height);
        }
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, SHEET, x, y, u, v, w, h, 256, 128);
    }
}
