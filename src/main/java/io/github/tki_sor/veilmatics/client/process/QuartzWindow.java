package io.github.tki_sor.veilmatics.client.process;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/// Pressure shell shared by the instruments and the recipe cutaway.
/// The two cuts slide apart before leaving the seed chuck.
public final class QuartzWindow {
    private static final int COPPER = 0xffb0764c;
    private static final int STEEL = 0xff46616a;

    private QuartzWindow() {}

    public static void draw(GuiGraphicsExtractor g, int x, int y, float fill, float cycle, boolean working, int lamp) {
        g.fill(x - 23, y - 23, x + 23, y + 24, INK);
        g.fill(x - 26, y - 19, x + 26, y + 19, INK);
        g.fill(x - 22, y - 22, x + 22, y + 22, STEEL);
        g.fill(x - 25, y - 18, x + 25, y + 18, STEEL);
        g.fill(x - 18, y - 18, x + 18, y + 18, 0xff10232b);
        int liquid = y + 18 - Math.round(34 * Math.clamp(fill, 0, 1));
        if (liquid < y + 18) {
            g.fill(x - 18, liquid, x + 18, y + 18, 0xff215165);
            g.fill(x - 17, liquid, x + 17, liquid + 1, 0xff58a9b6);
            if (working) {
                for (int i = 0; i < 5; i++) {
                    int dx = x + (i % 2 == 0 ? 1 : -1) * (12 + i);
                    int dy = y + 15 - (int) (138 * cycle + i * 11) % 32;
                    if (dy > liquid) g.fill(dx, dy, dx + 1, dy + 2, WATER);
                }
            }
        }

        for (int side = -1; side <= 1; side += 2) {
            int bar = x + side * 21, cap = y + side * 20;
            g.fill(bar - 2, y - 21, bar + 2, y + 21, COPPER);
            g.fill(bar - 2, y - 18, bar - 1, y + 17, GOLD);
            g.fill(x - 20, cap - 1, x + 20, cap + 1, side < 0 ? SILVER : INK);
            for (int row = -1; row <= 1; row += 2) {
                int bolt = y + row * 18;
                g.fill(bar - 3, bolt - 3, bar + 3, bolt + 3, INK);
                g.fill(bar - 2, bolt - 2, bar + 2, bolt + 2, STEEL);
                g.fill(bar - 1, bolt - 2, bar + 1, bolt - 1, SILVER);
            }
        }
        g.fill(x - 10, y - 25, x + 10, y - 17, INK);
        g.fill(x - 8, y - 23, x + 8, y - 19, COPPER);
        g.fill(x - 6, y - 23, x + 6, y - 22, GOLD);
        g.fill(x - 8, y + 18, x + 8, y + 24, INK);
        g.fill(x - 6, y + 20, x + 6, y + 22, lamp);

        if (cycle <= 0 && !working) return;
        int grains = Math.max(0, 11 - Math.round(cycle * 34));
        for (int i = 0; i < grains; i++) {
            int dx = x - 14 + (i * 7) % 30;
            int dy = y + 15 - (i * 4) % 6 - Math.round(cycle * (i % 3 + 1) * 8);
            g.fill(dx, dy, dx + 2, dy + 2, i % 2 == 0 ? GOLD : PAPER);
        }
        int spread = Math.round(7 * Math.clamp((cycle - .64f) * 4, 0, 1));
        int radius = 2 + Math.round(8 * Math.clamp((cycle - .12f) * 2, 0, 1));
        for (int sign = -1; sign <= 1; sign += 2) {
            int cy = y + sign * spread, cx = x - sign * spread / 2;
            int c = radius < 5 ? 0xffc1a4d7 : MINT;
            g.fill(cx - radius, cy - 2, cx + radius, cy + 4, INK);
            g.fill(cx - radius + 1, cy + 1, cx + radius - 1, cy + 3, 0xff3d7f8c);
            g.fill(cx - radius, cy - 1, cx + radius, cy + 1, c);
            g.fill(cx - radius + 1, cy - 2, cx + radius - 1, cy - 1, PAPER);
            if (radius > 4) g.fill(cx - radius + 3, cy - 1, cx - radius + 4, cy + 1, INK);
        }
    }
}
