package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

/// A 100 × 46 open drawbench. The mill and the recipe browser share its
/// take-up motion; the live dial advances only on a delivered stroke.
public final class WireCutaway {
    private static final int COPPER = 0xffc07545, DARK = 0xff744733, FRAME = 0xff466572;
    private WireCutaway() {}

    public static void draw(GuiGraphicsExtractor g, int x, int y, float phase, int heads, int turning,
                            boolean rolling, boolean strip, int accent) {
        g.fill(x + 6, y + 3, x + 94, y + 44, INK);
        g.fill(x + 7, y + 4, x + 93, y + 41, 0xff263e4c);
        g.fill(x + 8, y + 4, x + 92, y + 5, FRAME);
        g.fill(x + 11, y + 19, x + 89, y + 27, INK);
        g.fill(x, y + 22, x + 100, y + 24, DARK);
        if (rolling) {
            g.fill(x, y + (strip ? 20 : 22), x + 49, y + 24, COPPER);
            g.fill(x + 49, y + 22, x + 100, y + 24, COPPER);
            g.fill(x + 49, y + 22, x + 100, y + 23, GOLD);
            int tracer = (int)(phase * 95);
            g.fill(x + tracer, y + 21, x + tracer + 5, y + 24, PAPER);
        }
        wheel(g, x + 28, y + 14, phase, 1);
        if (heads == 0) {
            wheel(g, x + 72, y + 31, phase, -1);
            g.fill(x + 44, y + 11, x + 55, y + 21, FRAME);
            g.fill(x + 44, y + 25, x + 55, y + 35, FRAME);
            g.fill(x + 45, y + 18, x + 54, y + 21, GOLD);
            g.fill(x + 45, y + 25, x + 54, y + 28, COPPER);
            g.fill(x + 68, y + 11, x + 79, y + 14, accent);
            return;
        }
        int n = Integer.bitCount(heads);
        int live = Integer.bitCount(turning & heads);
        for (int i = 0; i < n; i++) {
            int u = x + 65 + 6 * i - 3 * n;
            g.fill(u, y + 7, u + 4, y + 9, i < live ? MINT : FRAME);
        }
        g.fill(x + 43, y + 20, x + 89, y + 26, SILVER);
        g.fill(x + 49, y + 12, x + 55, y + 34, FRAME);
        g.fill(x + 76, y + 12, x + 82, y + 34, FRAME);
        g.fill(x + 55, y + 15, x + 76, y + 31, DARK);
        for (int i = 0; i < 7; i++) {
            int u = x + 55 + 3 * i;
            g.fill(u, y + 15, u + 2, y + 30, COPPER);
            int shine = live == 0 ? 2 : 14 - (int)((phase * 14 + i) % 14);
            g.fill(u, y + 14 + shine, u + 2, y + 16 + shine, GOLD);
        }
        g.fill(x + 49, y + 12, x + 54, y + 13, SILVER);
        g.fill(x + 77, y + 12, x + 82, y + 13, SILVER);
    }

    private static void wheel(GuiGraphicsExtractor g, int x, int y, float phase, int sign) {
        g.fill(x-9, y-6, x+9, y+6, DARK);
        g.fill(x-6, y-9, x+6, y+9, DARK);
        g.fill(x-8, y-5, x+8, y+5, COPPER);
        g.fill(x-5, y-8, x+5, y+8, COPPER);
        int dx = (int)Math.round(5.8 * Math.cos(Math.PI * phase));
        int dy = sign * (int)Math.round(5.8 * Math.sin(Math.PI * phase));
        g.fill(x+dx-1, y+dy-1, x+dx+2, y+dy+2, GOLD);
        g.fill(x-dx-1, y-dy-1, x-dx+2, y-dy+2, GOLD);
        g.fill(x-3, y-3, x+3, y+3, INK);
        g.fill(x-2, y-2, x+2, y+1, SILVER);
    }
}
