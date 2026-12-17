package io.github.tki_sor.veilmatics.client.process;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// The shared spindle position is a function of paid work, never wall time.
/// Two laps, then a dwell with the blanks aligned for removal.
public final class LapFace {
    private LapFace() {}

    public static float rotation(float phase) {
        return 30 + 720 * eased(phase, .055f, .92f);
    }

    public static int finish(float phase) {
        if (phase < .27f) return 0xff879da9;
        if (phase < .58f) return 0xff83bfca;
        return 0xfface4de;
    }

    public static void draw(GuiGraphicsExtractor g, int x, int y, int blanks, float phase,
                            boolean wet, int indicator) {
        // The cut face and rest, not a progress pie.
        inset(g, x, y, 24, INK);
        inset(g, x, y, 22, 0xffbd8051);
        inset(g, x, y, 20, 0xff744637);
        inset(g, x, y, 18, wet ? 0xff285569 : 0xff283d48);
        if (wet) {
            g.fill(x - 6, y + 16, x + 6, y + 17, 0xff42849b);
            g.fill(x - 16, y - 5, x - 15, y + 4, 0xff74afbe);
        }
        if (blanks > 0) {
            double theta = Math.toRadians(rotation(phase));
            int dx = (int)Math.round(12 * Math.cos(theta));
            int dy = (int)Math.round(12 * Math.sin(theta));
            for (int i = 0; i < blanks; i++) {
                int cx = x + dx, cy = y + dy;
                inset(g, cx, cy, 6, 0xff10262d);
                inset(g, cx, cy, 5, 0xff4e858d);
                inset(g, cx, cy - 1, 4, finish(phase));
                g.fill(cx - 2, cy - 3, cx, cy - 1, PAPER);
                if (blanks == 4) {
                    int next = -dy;
                    dy = dx; dx = next;
                } else {
                    dx = -dx; dy = -dy;
                }
            }
        }
        // Cantilever and short vertical spindle.
        g.fill(x - 25, y - 17, x - 18, y + 4, INK);
        g.fill(x - 24, y - 16, x - 19, y + 3, 0xff567381);
        g.fill(x - 24, y - 4, x + 4, y + 4, 0xff162832);
        g.fill(x - 24, y - 3, x + 4, y + 1, 0xff708994);
        g.fill(x - 21, y - 2, x - 5, y, 0xffdba361);
        inset(g, x, y, 6, 0xff603c2c);
        inset(g, x, y - 1, 5, 0xffd69558);
        inset(g, x, y - 1, 3, 0xff34505c);
        g.fill(x - 24, y - 16, x - 19, y - 13, indicator);
    }

    private static void inset(GuiGraphicsExtractor g, int x, int y, int radius, int color) {
        int mid = Math.max(1, radius / 2);
        int edge = (radius * 4 + 2) / 5;
        g.fill(x - radius, y - mid, x + radius, y + mid, color);
        g.fill(x - edge, y - edge, x + edge, y + edge, color);
        g.fill(x - mid, y - radius, x + mid, y + radius, color);
    }
}
