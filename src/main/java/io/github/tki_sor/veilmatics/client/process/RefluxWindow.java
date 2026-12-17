package io.github.tki_sor.veilmatics.client.process;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// The same cutaway is used on the live bench and the recipe page. The
/// settling trays climb in the same order as the sections in the world.
public final class RefluxWindow {
    private RefluxWindow() {}

    public static void draw(GuiGraphicsExtractor g, int x, int y, int tiers, int pending, boolean running, double time) {
        int left = x - 22, right = x + 22, base = y + 29;
        int head = base - 14 - 14 * Math.clamp(tiers, 0, Reflux.TIERS);
        g.fill(left-4, base-13, right+4, base+2, INK);
        g.fill(left-3, base-12, right+3, base, 0xff476675);
        g.fill(left+1, base-11, right-1, base-2, 0xff1a3036);
        int level = Math.clamp(Math.round(40f * pending / Reflux.HOLD_MB), 0, 40);
        if (level > 0) {
            g.fill(x-20, base-10, x-20+level, base-4, 0xffab6741);
            g.fill(x-20, base-10, x-20+level, base-9, GOLD);
        }
        for (int i=1; i<4; i++) g.fill(x-20+10*i, base-6, x-19+10*i, base-3, SILVER);

        if (tiers == 0) return;
        g.fill(left, head, right, head+4, INK);
        g.fill(left+2, head+1, right-2, head+3, 0xffb87b54);
        for (int i=0; i<tiers; i++) {
            int top = base-13-14*(i+1);
            int copper = i == 0 ? 0xffbf7951 : i == 1 ? 0xff82998f : 0xff6bbab8;
            g.fill(left-1, top+2, right+1, top+14, INK);
            g.fill(left+1, top+2, right-1, top+13, 0xff536d76);
            g.fill(left+4, top+2, right-4, top+12, 0xff17303b);
            g.fill(left+4, top+7, right-4, top+12, 0xff285768);
            g.fill(left+5, top+7, right-5, top+8, copper);
            int wave = running ? (int) (time * 1.8) % 30 : 0;
            int drop = running ? (int) (time + i*4) % 7 : 0;
            if (running) {
                int px = (i & 1) == 0 ? left+5+wave : right-7-wave;
                g.fill(px, top+7, px+2, top+9, WATER);
                g.fill(px-4, top+9-drop, px-3, top+10-drop, MINT);
                g.fill(px+2, top+9-((drop+3)%7), px+3, top+10-((drop+3)%7), WATER);
            }
            g.fill(left, top+11, right, top+13, 0xff794732);
            g.fill(left+1, top+11, right-1, top+12, 0xffc3845c);
        }
    }
}
