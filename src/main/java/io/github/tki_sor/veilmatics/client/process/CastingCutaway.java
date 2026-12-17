package io.github.tki_sor.veilmatics.client.process;

import io.github.tki_sor.veilmatics.simulation.CastingRun;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

/// The orange stream narrows into sheet between two chilled rolls on every
/// fitted strand. The machine and its interactive recipe use the same tooling.
public final class CastingCutaway {
    private static final int BEAM = 0xff25414b, LIP = 0xff54737b, BRONZE = 0xffbd7443;
    private CastingCutaway() {}

    public static void frame(GuiGraphicsExtractor g) {
        g.fill(0, 19, 204, 122, 0xff152a33);
        g.fill(33, 32, 53, 84, INK);
        g.fill(56, 33, 165, 81, INK);
        g.fill(57, 34, 164, 80, BEAM);
        g.fill(57, 34, 164, 35, LIP);
        g.fill(57, 73, 164, 78, INK);
        g.fill(57, 75, 164, 76, 0xff36525b);
        g.fill(165, 53, 177, 59, INK);
        g.fill(165, 55, 177, 57, LIP);
    }

    public static void draw(GuiGraphicsExtractor g, float t, int metal, int width, int count, int hot,
                            boolean jammed, boolean wet) {
        int stop = 58 + 26*width;
        int color = switch (metal) {
            case CastingRun.STEEL -> 0xff92b5c5;
            case CastingRun.COPPER -> 0xffe28a4d;
            default -> 0xffe4dfc8;
        };
        g.fill(58, 36, stop, 42, 0xff172930);
        g.fill(58, 36, stop, 37, BRONZE);
        if (count > 0) g.fill(59, 38, 56 + 26*count, 40, t < .66f ? 0xffffaa53 : 0xff995030);
        g.fill(53, 62, stop, 64, wet ? 0xff439ac0 : LIP);
        for (int i = 0; i < 4; i++) {
            int x = 71 + 26*i;
            if (i >= width) {
                g.fill(x - 9, 46, x + 9, 69, 0xff1c343e);
                g.fill(x - 4, 56, x + 4, 58, LIP);
                g.fill(x - 1, 53, x + 1, 61, LIP);
                continue;
            }
            boolean active = i < count;
            g.fill(x - 5, 40, x + 5, 48, INK);
            g.fill(x - 4, 41, x + 4, 46, i < hot ? 0xffd36931 : BRONZE);
            g.fill(x - 4, 41, x + 4, 42, i < hot ? 0xffffcc71 : 0xffeda760);
            g.fill(x - 8, 48, x + 8, 71, INK);
            if (active) {
                int head = 44 + Math.round(33 * Math.clamp(t * 1.26f, 0, 1));
                int tail = 44 + Math.round(33 * Math.clamp((t - .49f) * 1.95f, 0, 1));
                if (head > tail) {
                    if (tail < 57) {
                        g.fill(x - 3, tail, x + 3, Math.min(head, 57), 0xfff99546);
                        g.fill(x - 2, tail, x, Math.min(head, 57), 0xffffdb8a);
                    }
                    if (head > 57) {
                        int top = Math.max(57, tail);
                        g.fill(x - 5, top, x + 5, head, color);
                        g.fill(x - 5, top, x - 4, head, PAPER);
                        g.fill(x + 3, top, x + 5, head, 0x850d2431);
                    }
                }
            }
            for (int side = -1; side <= 1; side += 2) {
                int x0 = x + (side == -1 ? -11 : 5);
                g.fill(x0, 49, x0 + 6, 61, INK);
                g.fill(x0 + 1, 50, x0 + 5, 60, 0xff71929d);
                int shine = active ? Math.floorMod((int)(t * 24) * side, 4) : 1;
                g.fill(x0 + 1 + shine, 50, x0 + 2 + shine, 60, 0xffbbd1d5);
            }
            if (active && wet && t > .43f && t < .86f) {
                int wave = (int)(t * 11) % 3;
                g.fill(x-8, 64-wave, x-5, 65-wave, 0xff84d8f3);
                g.fill(x+5, 62+wave, x+8, 63+wave, 0xff84d8f3);
            }
            g.fill(x - 10, 71, x + 10, 73, jammed ? RED : active ? MINT : LIP);
        }
        int reach = Math.clamp(Math.round(t*25), 0, 25);
        if (count > 0 && reach > 0) {
            g.fill(164, 55, 164 + Math.min(reach, 12), 57, color);
            if (reach > 12) g.fill(172, 53, 175, 55, color);
        }
    }
}
