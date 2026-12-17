package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

/// Shared side elevation of the cutter rail. Empty stations stay unlit and the
/// turned rim appears tooth by tooth rather than as an unrelated progress icon.
public final class LatheCutaway {
    private static final int COPPER = 0xFFBD7443;
    private static final int BED = 0xff233f49, EDGE = 0xff466470, IDLE = 0xff536c73;
    private static final int[] X = {0, 3, 6, 8, 8, 8, 6, 3, 0, -3, -6, -8, -8, -8, -6, -3};
    private static final int[] Y = {-8, -8, -6, -3, 0, 3, 6, 8, 8, 8, 6, 3, 0, -3, -6, -8};
    private LatheCutaway() {}

    public static void frame(GuiGraphicsExtractor g) {
        g.fill(0, 19, 204, 122, 0xff152a33);
        g.fill(27, 53, 177, 59, INK);
        g.fill(28, 55, 46, 57, COPPER);
        g.fill(37, 33, 167, 76, INK);
        g.fill(38, 34, 166, 75, BED);
        g.fill(38, 34, 166, 35, EDGE);
        g.fill(38, 39, 166, 44, INK);
        g.fill(38, 40, 166, 42, SILVER);
        g.fill(38, 71, 166, 73, EDGE);
        g.fill(41, 84, 163, 89, INK);
    }

    public static void bed(GuiGraphicsExtractor g, float t, int width, int active, boolean jam, boolean trial) {
        int stop = 38 + 32 * width;
        g.fill(39, 40, stop, 42, COPPER);
        for (int i = 0; i < 4; ++i) {
            int x = 54 + 32 * i;
            if (i >= width) {
                g.fill(x - 12, 46, x + 12, 70, 0xff19323b);
                if (trial) {
                    g.fill(x - 4, 57, x + 5, 58, SILVER);
                    g.fill(x, 53, x + 1, 62, SILVER);
                }
                continue;
            }
            boolean stock = i < active;
            int lamp = !stock ? IDLE : jam ? GOLD : MINT;
            g.fill(x - 12, 44, x + 13, 71, INK);
            g.fill(x - 11, 46, x + 12, 69, 0xff305361);
            g.fill(x - 7, 37, x + 8, 46, INK);
            g.fill(x - 6, 38, x + 7, 45, 0xff965137);
            g.fill(x - 6, 38, x + 7, 40, GOLD);
            g.fill(x - 3, 70, x + 4, 72, lamp);
            if (!stock) {
                g.fill(x - 6, 55, x + 7, 60, EDGE);
                g.fill(x - 2, 51, x + 3, 64, EDGE);
                continue;
            }
            int cy = 57;
            if (t < .1f) {
                g.fill(x - 8, cy - 8, x + 9, cy + 9, 0xff698b92);
                g.fill(x - 8, cy - 8, x + 9, cy - 6, PAPER);
                g.fill(x - 8, cy - 6, x + 7, cy + 7, SILVER);
            } else {
                int steps = Math.clamp((int) ((t - .1f) * 21.1f), 0, 16);
                g.fill(x - 4, cy - 7, x + 5, cy + 8, SILVER);
                g.fill(x - 7, cy - 4, x + 8, cy + 5, SILVER);
                for (int tooth = 0; tooth < 16; tooth += 2) {
                    int shift = (tooth - steps) & 15;
                    int u = x + X[shift], v = cy + Y[shift];
                    int color = tooth < steps ? PAPER : IDLE;
                    g.fill(u - 2, v - 2, u + 3, v + 3, color);
                }
            }
            g.fill(x - 4, cy - 4, x + 5, cy + 5, INK);
            g.fill(x - 3, cy - 3, x + 4, cy + 4, COPPER);
            g.fill(x - 1, cy - 1, x + 2, cy + 2, INK);
            int feed = t < .1f ? Math.round(t * 40) : t < .86f ? 4 : Math.round((1 - t) * 28);
            int cursor = x + Math.round(4 * (float) Math.sin(t * Math.PI * 2));
            g.fill(cursor - 2, 41, cursor + 3, 45 + feed, GOLD);
            g.fill(cursor - 1, 42, cursor + 2, 44 + feed, COPPER);
        }
        int ink = jam ? GOLD : MINT;
        g.fill(167, 55, 167 + Math.round(9 * t), 57, ink);
        for (int i = 0; i < 4; i++) g.fill(171 - i, 55 - i, 173 - i, 57 + i, t > .84f ? ink : SILVER);
        g.fill(42, 85, 42 + Math.round(120 * t), 88, jam ? GOLD : MINT);
    }
}
