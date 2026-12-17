package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

/// A wet drum in section. One wheel carries the dense cut over the top;
/// the uncollected fraction follows the current under the drum.
public final class MagnetCutaway {
    public static final int CX = 103, CY = 57;
    private static final int RIM = 0xff41606b, STEEL = 0xff2c444c, COPPER = 0xffbe7346;
    private static final int[] AX = {0, 5, 9, 13, 16, 18, 18, 18, 16, 13, 9, 5, 0, -5, -9, -13, -16, -18, -18, -18, -16, -13, -9, -5};
    private MagnetCutaway() {}

    public static void frame(GuiGraphicsExtractor g) {
        g.fill(0, 19, 204, 122, 0xff172c36);
        g.fill(8, 30, 30, 83, INK);
        g.fill(10, 32, 28, 81, 0xff263d48);
        g.fill(29, 66, 52, 70, INK);
        g.fill(49, 66, 53, 80, INK);
        g.fill(50, 77, 160, 85, INK);
        g.fill(62, 73, 155, 86, RIM);
        g.fill(63, 71, 154, 83, INK);
        for (int i = 0; i < 6; i++) {
            g.fill(56 + i * 4, 43 + 4 * i, 62 + i * 4, 50 + 4 * i, INK);
            g.fill(56 + i * 4, 43 + 4 * i, 61 + i * 4, 45 + 4 * i, 0xff9a835d);
        }
        g.fill(116, 36, 173, 43, INK);
        g.fill(117, 38, 172, 39, 0xff9b5445);
        g.fill(154, 75, 173, 82, INK);
        g.fill(155, 78, 172, 79, 0xff657c82);
        for (int i = 0; i < 5; ++i) {
            g.fill(169 - i, 38 - i, 171 - i, 39 + i, RED);
            g.fill(169 - i, 78 - i, 171 - i, 79 + i, SILVER);
        }
        for (int i = 0; i < 4; i++) {
            g.fill(59 + 5 * i, 71, 63 + 5 * i, 78, RIM);
            g.fill(61 + 5 * i, 71, 63 + 5 * i, 78, 0xff77949d);
        }
    }

    public static void draw(GuiGraphicsExtractor g, float t, boolean stocked, boolean wet, int blocked) {
        if (wet) {
            g.fill(29, 67, 52, 69, WATER);
            g.fill(50, 67, 52, 80, WATER);
            g.fill(51, 78, 145, 80, 0xff32697e);
            g.fill(64, 73, 152, 82, 0xff27566b);
            g.fill(64, 73, 152, 74, 0xff60b5bd);
            if (stocked) for (int i = 0; i < 4; i++) {
                int x = 66 + (20 * i + Math.round(t * 80)) % 80;
                g.fill(x, 76 + (i & 1), x + 5, 77 + (i & 1), 0xff65b2b8);
            }
        }
        int steps = Math.round(t * 24);
        g.fill(CX - 16, CY - 13, CX + 17, CY + 14, INK);
        g.fill(CX - 13, CY - 16, CX + 14, CY + 17, INK);
        g.fill(CX - 10, CY - 14, CX + 11, CY + 15, STEEL);
        g.fill(CX - 14, CY - 10, CX + 15, CY + 11, STEEL);
        for (int i = 0; i < 24; ++i) {
            int dx = AX[i], dy = -AX[(i + 6) % 24];
            int x = CX + dx, y = CY + dy;
            g.fill(x - 2, y - 2, x + 3, y + 3, i < steps ? GOLD : RIM);
            if ((i + 24 - steps) % 6 == 0) {
                int u = CX + 3 * dx / 5, v = CY + 3 * dy / 5;
                g.fill(u - 2, v - 2, u + 3, v + 3, COPPER);
                g.fill(u - 2, v - 2, u + 3, v - 1, GOLD);
            }
        }
        g.fill(CX - 6, CY - 6, CX + 7, CY + 7, INK);
        g.fill(CX - 4, CY - 4, CX + 5, CY + 5, COPPER);
        g.fill(CX - 2, CY - 2, CX + 3, CY + 3, blocked != 0 ? GOLD : stocked && wet ? MINT : SILVER);
        if (stocked) {
            int q = Math.min(24, Math.round(t * 72));
            if (t <= .44f) {
                g.fill(55 + q, 39 + q, 60 + q, 43 + q, 0xffd8bb7e);
                g.fill(55 + q, 38 + q, 59 + q, 40 + q, PAPER);
            }
            if (t > .33f) {
                float run = Math.clamp((t - .33f) / .67f, 0, 1);
                int x = 79 + Math.round(83 * run);
                g.fill(x - 3, 76, x + 4, 81, SILVER);
                g.fill(x - 3, 75, x + 3, 78, 0xffecebd8);
                double theta = Math.PI * (.88 + Math.min(1, run * 1.55) * .95);
                float exit = Math.clamp((run - .645f) / .355f, 0, 1);
                x = CX + (int) Math.round(23 * Math.cos(theta)) + Math.round(39 * exit);
                int y = CY + (int) Math.round(23 * Math.sin(theta)) - Math.round(7 * exit);
                g.fill(x - 3, y - 1, x + 4, y + 3, 0xffa3453c);
                g.fill(x - 2, y - 3, x + 2, y + 1, RED);
            }
        }
        for (int lane = 1; lane <= 2; lane++) {
            if ((blocked & lane) == 0) continue;
            int y = lane == 1 ? 38 : 78;
            g.fill(161, y - 6, 165, y + 7, INK);
            g.fill(162, y - 5, 164, y + 6, GOLD);
        }
    }
}
