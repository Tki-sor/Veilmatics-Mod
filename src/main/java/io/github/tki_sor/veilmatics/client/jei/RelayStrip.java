package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/// Three stylus traces etched onto the same strip as the playhead. Only cache
/// transitions, never one GUI quad per tick per frame. Input = bit 2, outputs = bits 0, 1.
final class RelayStrip {
    private static final int LEFT = 11, WIDTH = 182;
    private static final int[] COLORS = {0xfffa805e, 0xff6edfc4, 0xfff1af56};
    private static final int[] BITS = {4, 1, 2};
    private static final Identifier PARTS = ProcessArt.texture("interlock_parts");
    static final ProcessPlate.Scrubber REEL = new ProcessPlate.Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= 6 && x < 198 && y >= 96 && y < 121;
        }

        @Override public double fraction(double x, double y) {
            return Math.clamp((x - LEFT) / WIDTH, 0, 1);
        }
    };

    private record Cut(int x1, int y1, int x2, int y2, int color) {}
    private final List<Cut> cuts;

    RelayStrip(int ticks, IntUnaryOperator pins) {
        List<Cut> pen = new ArrayList<>();
        for (int row = 0; row < 3; row++) {
            int start = 0, bottom = 104 + row * 5;
            boolean high = (pins.applyAsInt(0) & BITS[row]) != 0;
            for (int t = 1; t <= ticks; t++) {
                boolean next = t < ticks && (pins.applyAsInt(t) & BITS[row]) != 0;
                if (t < ticks && next == high) continue;
                int a = LEFT + WIDTH * start / ticks, b = LEFT + WIDTH * t / ticks;
                int y = high ? bottom - 3 : bottom;
                if (a < b) pen.add(new Cut(a, y, b, y + 1, high ? COLORS[row] : (COLORS[row] & 0xffffff) | 0x70000000));
                if (t < ticks) pen.add(new Cut(b, bottom - 3, b + 1, bottom + 1, COLORS[row]));
                start = t;
                high = next;
            }
        }
        cuts = List.copyOf(pen);
    }

    void draw(GuiGraphicsExtractor g, double phase, boolean paused) {
        for (var cut : cuts) g.fill(cut.x1, cut.y1, cut.x2, cut.y2, cut.color);
        int x = LEFT + (int) (phase * WIDTH);
        if (x < LEFT + WIDTH) g.fill(x + 1, 99, LEFT + WIDTH, 116, 0x39081821);
        part(g, x - 4, 96, paused ? 42 : 32, 31, 9, 24);
    }

    static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, width, height, 128, 80);
    }
}
