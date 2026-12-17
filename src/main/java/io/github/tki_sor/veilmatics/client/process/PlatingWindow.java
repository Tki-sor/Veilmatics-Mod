package io.github.tki_sor.veilmatics.client.process;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/// A section through the hanging rack. The machine and JEI scrubber share
/// the same lifting stroke, but only the live panel can run short of water.
public final class PlatingWindow {
    private PlatingWindow() {}

    public static void draw(GuiGraphicsExtractor g, int x, int y, float phase, float fill, boolean loaded, int lamp) {
        float dip = loaded ? eased(phase, .04f, .34f) - eased(phase, .59f, .875f) : 0;
        int head = y - 22 + Math.round(20 * dip);
        int surface = y + 23 - Math.clamp(Math.round(22 * fill), 0, 22);
        int height = Math.round(18 * eased(phase, .36f, .73f));
        g.fill(x-27, y-26, x+27, y+27, INK);
        g.fill(x-21, y-24, x+21, y+24, 0xff213e48);
        for (int side = -1; side <= 1; side += 2) {
            int pin = x + side * 18;
            g.fill(pin-1, y-22, pin+1, y+20, 0xff56727e);
            g.fill(pin-3, y-1, pin+3, y+21, 0xff794128);
            g.fill(pin-2, y, pin+1, y+20, 0xffcd8050);
            g.fill(pin-3, y-2, pin+3, y+1, GOLD);
            int rim = x + side * 24;
            g.fill(rim-2, y-25, rim+2, y+25, 0xff475c62);
            g.fill(rim-2, y-23, rim+2, y-19, side < 0 ? lamp : 0xff82a2ac);
        }
        if (loaded) {
            g.fill(x-12, head+3, x+12, head+22, 0xff5c9098);
            g.fill(x-10, head+4, x+10, head+21, 0xffb6d7d1);
            if (height > 0) {
                for (int dx = -8; dx <= 7; dx += 5) {
                    g.fill(x+dx, head+21-height, x+dx+2, head+21, 0xff974525);
                    g.fill(x+dx, head+21-height, x+dx+1, head+21, 0xffe19149);
                }
                if (height >= 9) {
                    g.fill(x-8, head+12, x+9, head+14, 0xffb66d37);
                    g.fill(x-5, head+10, x+5, head+17, INK);
                    g.fill(x-3, head+11, x+3, head+15, 0xff477181);
                }
            }
        }
        g.fill(x-20, head-1, x+20, head+4, INK);
        g.fill(x-20, head, x+20, head+2, SILVER);
        g.fill(x-6, head-2, x+6, head+4, 0xffa8603a);
        g.fill(x-6, head-2, x+6, head, GOLD);
        if (surface < y+23) {
            g.fill(x-21, surface, x+21, y+23, 0x844699b9);
            g.fill(x-21, surface, x+21, surface+1, WATER);
            int crest = Math.round(5 * dip);
            g.fill(x-15-crest, surface-1, x-7-crest, surface, 0xffb9e9ee);
            if (surface < y+21) g.fill(x+4+crest, surface+2, x+12+crest, surface+3, 0xffb9e9ee);
        }
        g.fill(x-25, y+24, x+25, y+26, 0xff617986);
    }
}
