package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

/// The cut precedes the press. Waste follows the wet gutter only when
/// the player has built a pulp screen; dry sawing has no side product.
public final class TimberCutaway {
    private static final int SHELL = 0xff34515b, BRASS = 0xffb57543, CHEEK = 0xff503528;
    private static final int[] X = {0,4,7,10,11,10,7,4,0,-4,-7,-10,-11,-10,-7,-4};
    private static final int[] Y = {-11,-10,-7,-4,0,4,7,10,11,10,7,4,0,-4,-7,-10};
    private static final int[] RADII = {3,5,6,7,8,8,9,9,9,10,9,9,9,8,8,7,6,5,3};
    private static final int WOOD = 0xffd0a66a, EDGE = 0xff95613b, SAP = 0xfff7d998;
    private TimberCutaway() {}

    public static void frame(GuiGraphicsExtractor g) {
        g.fill(0, 19, 204, 122, 0xff162831);
        g.fill(8, 30, 30, 83, INK);
        g.fill(10, 32, 28, 81, 0xff263d48);
        g.fill(65, 101, 151, 116, INK);
        g.fill(67, 102, 149, 115, 0xff233d43);
        g.fill(60, 59, 158, 65, 0xff3a5457);
        g.fill(51, 41, 153, 45, INK);
        for (int n = 0; n < 4; n++) g.fill(147 + n * 5, 44 - n, 153 + n * 5, 46 - n, BRASS);
    }

    private static void disk(GuiGraphicsExtractor g, int cx, int cy, float t) {
        int angle = (int)(t * 44);
        for (int i = 0; i < 16; i += 2) {
            int k = (angle + i) & 15, x = cx + X[k], y = cy + Y[k];
            g.fill(x - 1, y - 1, x + 2, y + 2, i == 0 ? GOLD : SILVER);
        }
        for (int i = 0; i < RADII.length; i++) {
            int r = RADII[i];
            g.fill(cx - r, cy - 9 + i, cx + r + 1, cy - 8 + i, i < 8 ? 0xff859c9d : 0xff587681);
        }
        int k = angle & 15;
        g.fill(cx - 6, cy - 4, cx + 7, cy + 5, SHELL);
        g.fill(cx - 4, cy - 6, cx + 5, cy + 7, SHELL);
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, BRASS);
        g.fill(cx - 2, cy - 2, cx + 3, cy, GOLD);
        int u = cx + X[k] * 2 / 3, v = cy + Y[k] * 2 / 3;
        g.fill(u - 1, v - 1, u + 2, v + 2, 0xffcfdfdc);
    }

    /// 100 × 49 pixels. Coordinates are local to either the panel or JEI.
    public static void draw(GuiGraphicsExtractor g, int x, int y, float t,
                            boolean loaded, int screens, boolean water, int jam) {
        g.fill(x, y + 22, x + 100, y + 28, INK);
        g.fill(x + 1, y + 22, x + 99, y + 23, 0xff729099);
        g.fill(x + 4, y + 24, x + 96, y + 27, SHELL);
        for (int k = 0; k < 10; k++) {
            int p = x + 3 + k * 10;
            g.fill(p, y + 24, p + 4, y + 27, 0xff9b7955);
            g.fill(p + 1, y + 25, p + 3, y + 26, 0xffecd29b);
        }

        if (loaded) {
            float position = Math.clamp(t / .88f, 0, 1);
            int a = Math.round(position * 74), b = Math.min(a + 26, 44);
            if (a < 44) {
                g.fill(x + a, y + 9, x + b, y + 22, CHEEK);
                g.fill(x + a, y + 10, x + b, y + 21, EDGE);
                g.fill(x + a, y + 12, x + b, y + 14, WOOD);
                if (b - a > 7) g.fill(x + a + 3, y + 15, x + b - 2, y + 16, CHEEK);
                g.fill(x + a, y + 11, x + Math.min(a + 3, b), y + 20, SAP);
                g.fill(x + a, y + 14, x + Math.min(a + 2, b), y + 18, BRASS);
            }
            int h = Math.max(a, 44);
            if (a + 26 > h) for (int k = 0; k < 5; k++) {
                int q = y + 8 + k * 3;
                g.fill(x + h, q, x + a + 26, q + 2, WOOD);
                g.fill(x + h, q, x + a + 26, q + 1, (k & 1) == 1 ? SAP : 0xffe6b674);
            }
        }
        disk(g, x + 44, y + 12, t);
        if (jam == 1) g.fill(x + 98, y + 8, x + 100, y + 27, RED);
        if (screens <= 0) return;
        int press = y + (int)(4 * Math.max(0, 1f - Math.abs(.74f - t) * 10f));
        g.fill(x + 34, y + 29, x + 92, y + 46, INK);
        g.fill(x + 35, y + 35, x + 91, y + 45, SHELL);
        g.fill(x + 36, y + 39, x + 67, y + 44, water ? 0xff427f9b : 0xff283840);
        if (water) {
            int wave = (int)(t * 37) % 21;
            g.fill(x + 37 + wave, y + 39, x + 44 + wave, y + 40, 0xff78c3d9);
        }
        for (int k = 0; k < 8; k++) {
            int p = x + 53 + 4 * k;
            g.fill(p, y + 30, p + 3, y + 33, k < screens ? GOLD : SHELL);
        }
        g.fill(x + 65, press + 34, x + 87, press + 38, EDGE);
        g.fill(x + 66, press + 34, x + 86, press + 35, 0xffdba06c);
        g.fill(x + 62, y + 43, x + 99, y + 46, 0xff6d9a9b);
        if (loaded && t > .23f && t < .76f) for (int i = 0; i < 8; i++) {
            float p = (t * 3.6f + .13f * i) % 1;
            int u = x + 42 + (int)(23 * p * p), v = y + 18 + (int)(22 * p);
            g.fill(u, v, u + 2, v + 2, WOOD);
        }
        if (loaded && t > .62f) {
            int u = x + 67 + Math.round(17f * Math.clamp((t - .78f) / .22f, 0f, 1f));
            if (screens >= 4) g.fill(u + 1, y + 39, u + 16, y + 40, SILVER);
            g.fill(u - 1, y + 41, u + 15, y + 43, PAPER);
        }
        if (jam == 2) g.fill(x + 98, y + 35, x + 100, y + 47, RED);
    }
}
