package io.github.tki_sor.veilmatics.client.process;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.simulation.GlassRun;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// A small section through the working lip. The roller count below the
/// ribbon is literal, including on a short water-intensive installation.
public final class DrawLedge {
    private DrawLedge() {}

    public static void band(GuiGraphicsExtractor g, int x, int y, float phase) {
        int die = x + 54;
        g.fill(die, y + 8, die + 6, y + 20, INK);
        g.fill(die + 1, y + 9, die + 5, y + 13, GOLD);
        if (phase < .65f) return;
        int length = Math.min(12, (int)((phase - .65f) * 40));
        int tip = die + 5 + length;
        g.fill(die + 5, y + 12, tip, y + 18, 0xff5f989e);
        g.fill(die + 5, y + 13, tip, y + 14, MINT);
        for (int i = tip - 1; i > die + 4; i -= 7) g.fill(i, y + 12, i + 1, y + 18, GOLD);
    }

    public static void draw(GuiGraphicsExtractor g, int x, int y, int rollers, float phase, boolean moving, double now) {
        int melt = Math.clamp((int) (phase * 21), 0, 11);
        int head = x + 21, right = x + 65;
        g.fill(x + 1, y + 2, head - 2, y + 25, INK);
        g.fill(x + 4, y + 5, head - 5, y + 17, 0xff432d2a);
        if (melt > 0) {
            int top = y + 17 - melt;
            g.fill(x + 4, top, head - 5, y + 17, 0xffbd5d39);
            g.fill(x + 4, top, head - 5, top + 2, GOLD);
            if (moving && melt >= 6) {
                int ix = x + 5 + (int)(now * .4 % 8);
                g.fill(ix, top, ix + 2, top + 1, PAPER);
            }
        }
        g.fill(x, y, head, y + 3, 0xffa96846);
        g.fill(x + 1, y, head - 1, y + 1, 0xffdfa367);
        g.fill(x + 2, y + 19, head, y + 22, 0xff536f7a);
        g.fill(x + 2, y + 23, head - 3, y + 25, 0xff966042);
        if (rollers <= 0) {
            // Four castings. Each fades to blue as the die fills.
            for (int i = 0; i < GlassRun.BLOCKS; i++) {
                int left = head + 1 + 11 * i;
                float cycle = phase * 6 - 2 - i;
                int fill = Math.clamp((int) (cycle * 10), 0, 10);
                g.fill(left, y + 12, left + 10, y + 25, INK);
                if (fill <= 0) continue;
                g.fill(left + 1, y + 23 - fill, left + 9, y + 23, cycle >= 1 ? 0xff37717d : 0xffc56740);
                g.fill(left + 1, y + 23 - fill, left + 9, y + 24 - fill, cycle >= 1 ? WATER : GOLD);
                if (cycle >= 1) g.fill(left + 2, y + 15, left + 3, y + 21, MINT);
            }
            return;
        }
        int strip = Math.clamp(Math.round((phase - .28f) * 64), 0, 44);
        g.fill(head, y + 18, right, y + 24, INK);
        for (int i = 0; i < rollers; i++) {
            int center = head + 22 * (i * 2 + 1) / rollers;
            int notch = moving ? (int)(now * .3 % 4) : 0;
            g.fill(center - 2, y + 19, center + 2, y + 23, 0xff537585);
            g.fill(center - 2 + notch, y + 19, center - 1 + notch, y + 21, SILVER);
        }
        if (strip > 0) {
            int at = head - 5;
            g.fill(at, y + 13, head + strip, y + 18, 0xffba623a);
            g.fill(at, y + 13, head + strip, y + 14, GOLD);
            if (strip > 11) {
                g.fill(head + 11, y + 13, head + strip, y + 18, 0xff58989e);
                g.fill(head + 11, y + 13, head + strip, y + 14, MINT);
                for (int i = 1; i < GlassRun.PLATES; i++) {
                    int line = head + strip - i * 4;
                    if (line < head + 11) break;
                    g.fill(line, y + 14, line + 1, y + 18, 0xff90cabe);
                }
            }
        }
        // The cooling spray hangs off the feed above the furnace, not in midair.
        g.fill(head, y + 1, head + 30, y + 3, 0xff355666);
        g.fill(head + 1, y + 1, head + 31, y + 2, 0xff7199a2);
        g.fill(head + 25, y, head + 27, y + 4, 0xffb2794a);
        g.fill(head + 29, y + 1, right, y + 4, 0xff587e89);
        g.fill(head + 33, y + 4, head + 39, y + 6, WATER);
        if (moving && strip >= 31)
            for (int i = 0; i < 3; i++) {
                int px = head + 33 + i * 2, py = y + 6 + (int)(now + 3 * i) % 5;
                g.fill(px, py, px + 1, py + 2, WATER);
            }
    }
}
