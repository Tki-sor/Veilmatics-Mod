package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

/// Profile of the same dark skirt, projecting spout and shallow copper
/// trough as the world model. The eight dimples belong to the pan itself.
public final class BrineCutaway {
    private BrineCutaway() {}

    public static void frame(GuiGraphicsExtractor g) {
        g.fill(0, 19, 204, 98, 0xff132631);
        g.fill(0, 98, 204, 122, INK);
        g.fill(0, 97, 204, 98, 0xff33505b);
        g.fill(74, 106, 143, 111, 0xff20353c);
        g.fill(58, 35, 155, 90, 0xff12222a);
        g.fill(66, 86, 147, 89, 0xff0c161c);
        g.fill(71, 78, 142, 87, 0xff29434f);
        for (int x : SUPPORT) {
            g.fill(x, 75, x + 9, 87, 0xff405963);
            g.fill(x, 77, x + 7, 79, 0xff758987);
        }
        // Bridge the two fittings. Brine is separated at the head of
        // the shaft; it is never represented by a consumable bucket.
        g.fill(48, 44, 82, 52, INK);
        g.fill(49, 45, 82, 50, 0xff8a5138);
        g.fill(49, 45, 82, 47, 0xffd48c53);
        g.fill(74, 46, 82, 55, 0xffac6640);
        g.fill(75, 46, 77, 54, 0xffe5a361);
        g.fill(73, 52, 83, 56, 0xff633d30);
        g.fill(73, 52, 83, 54, 0xffefb673);
        g.fill(60, 58, 151, 75, 0xff07171f);
        g.fill(64, 74, 147, 78, 0xff5d7980);
        g.fill(69, 77, 142, 82, 0xff354c55);
        g.fill(70, 78, 141, 80, 0xff243a45);
        for (int x : SIDES) {
            g.fill(x, 59, x + 6, 75, 0xff455c63);
            g.fill(x - 1, 56, x + 7, 61, 0xffb66c41);
            g.fill(x - 1, 56, x + 7, 58, 0xffe6ab72);
        }
    }

    private static final int[] SUPPORT = { 73, 130 };
    private static final int[] SIDES = { 61, 144 };

    public static void layer(GuiGraphicsExtractor g, int count, boolean copper, float t,
                             boolean flowing, boolean blocked) {
        int level = 74 - count * 2;
        if (count > 0) {
            g.fill(67, level, 144, 74, copper ? 0xff3c6c87 : 0xff2c6970);
            g.fill(67, level, 144, level + 1, WATER);
            g.fill(69, level + 1, 74, level + 2, 0xff4d9c9b);
            if (flowing && t < .26f) {
                int y = (int) (56 + (level - 56) * t / .26f);
                g.fill(76, y - 2, 80, y + 1, WATER);
                g.fill(77, y - 4, 79, y, MINT);
            }
            float lift = flowing ? Math.clamp((t - .87f) / .13f, 0, 1) : 0;
            float grow = Math.clamp(t * 1.25f, 0, 1);
            int y = 73 - Math.round(lift * 10);
            if (copper) {
                tip(g, 91, y, 4, Math.round(grow * 22), true);
                tip(g, 103, y, 5, Math.round(grow * 34), true);
                tip(g, 115, y, 4, Math.round(grow * 25), true);
                tip(g, 126, y, 3, Math.round(grow * 15), true);
            } else {
                tip(g, 99, y, 8, Math.round(grow * 34), false);
                tip(g, 119, y, 7, Math.round(grow * 24), false);
            }
            if (level < y) g.fill(67, level, 144, y, 0x53297485);
        }
        for (int i = 0; i < 8; i++) {
            int x = 74 + i * 8;
            g.fill(x, 77, x + 6, 80, i < count ? i == 7 ? GOLD : WATER : INK);
        }
        int color = blocked ? GOLD : t > .84f ? MINT : 0xff48606a;
        g.fill(153, 55, 166, 58, color);
        for (int i = 0; i < 4; i++) g.fill(163 + i, 51 + i, 165 + i, 62 - i, color);
    }

    private static void tip(GuiGraphicsExtractor g, int x, int base, int w, int height, boolean violet) {
        if (height < 2) return;
        int dark = violet ? 0xff885ca7 : 0xffaf9287;
        int cut = violet ? 0xffbf8cda : 0xffddcec2;
        int bright = violet ? 0xffebd4fd : 0xfffff5de;
        int y = base - height;
        int d = Math.min(w, height / 2);
        g.fill(x - w, y + d, x + w, base, dark);
        g.fill(x - w, y + d, x + 1, base, cut);
        for (int i = 0; i < d; i++) g.fill(x - w + i, y + d - i, x + w - i, y + d - i + 1, bright);
        g.fill(x - w + 1, y + d, x - w + 2, base - 1, bright);
    }
}
