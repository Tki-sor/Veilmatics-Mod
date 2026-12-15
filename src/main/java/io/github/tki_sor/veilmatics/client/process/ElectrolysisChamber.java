package io.github.tki_sor.veilmatics.client.process;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/// A common cutaway for the running machine and the recipe. The console supplies a
/// server-derived phase. A recipe may hold any phase without ever editing the machine.
public final class ElectrolysisChamber {
    public enum Product { CRYSTAL, COPPER, IRON }

    private static final int[] ELECTRODES = {76, 119};
    private ElectrolysisChamber() {}

    public static void draw(GuiGraphicsExtractor g, float phase, boolean running) {
        draw(g, phase, running, Product.CRYSTAL, true);
    }

    public static void draw(GuiGraphicsExtractor g, float phase, boolean running, Product result, boolean wet) {
        float p = running ? Math.clamp(phase, 0, 1) : 0;
        float fill = wet ? running ? .48F + .5F * (ramp(p, 0, .1F) - ramp(p, .8F, 1)) : .42F : 0;
        int volume = Math.round(33 * fill);
        int surface = 95 - volume;
        boolean live = p >= .22F && p < .76F;
        int frame = live ? (int) (p * 32) % 8 : 0;
        if (volume != 0) {
            if (live) {
                sprite(g, 72, surface, frame % 2 * 64, 104 + frame / 2 * 36, 55, volume);
            } else {
                g.fill(72, surface, 127, 95, 0xFF18516C);
                g.fill(72, surface + 1, 127, surface + 4, 0xFF226F88);
                g.fill(72, surface, 127, surface + 1, 0xFF67C9CD);
            }
        }
        int stroke = Math.round(8 * (ramp(p, .12F, .25F) - ramp(p, .74F, .82F)));
        for (int x : ELECTRODES) {
            boolean plus = x < 90;
            int tip = 78 + stroke;
            g.fill(x - 2, 59, x + 4, tip, INK);
            g.fill(x - 1, 59, x + 3, tip - 1, plus ? 0xFF85412E : 0xFF486576);
            g.fill(x, 59, x + 1, tip - 2, plus ? GOLD : SILVER);
            g.fill(x - 3, 63 + stroke / 2, x + 5, 67 + stroke / 2, INK);
            g.fill(x - 2, 64 + stroke / 2, x + 4, 66 + stroke / 2, plus ? 0xFFCC7F45 : 0xFF658491);
            if (live) {
                int color = plus ? GOLD : MINT;
                g.fill(x - 2, tip - 2, x + 4, tip, color);
                g.fill(x, tip - 1, x + 2, tip + 2 + frame % 2, color);
                g.fill(x, tip - 2, x + 2, tip, PAPER);
            }
        }
        if (p >= .1F && p < .95F) {
            int entering = Math.round(10 * ramp(p, .1F, .22F));
            int lift = Math.round(12 * ramp(p, .76F, .91F));
            int dx = Math.round(13 * ramp(p, .86F, .95F));
            int x = 90 + dx, y = 65 + entering - lift;
            int growth = Math.clamp((int) (ramp(p, .25F, .72F) * 4), 0, 3);
            sprite(g, x, y, growth * 20, 32 + result.ordinal() * 16, 19, 14);
            g.fill(x - 1, y + 11, x + 20, y + 13, INK);
            g.fill(x, y + 11, x + 18, y + 12, 0xFF8CAFB8);
            if (live) {
                int scan = 1 + Math.floorMod((int) (p * 92), 10);
                g.fill(x + 3, y + scan, x + 16, y + scan + 1, 0xD4BFFDEC);
                g.fill(x + 11, y + scan, x + 14, y + scan + 1, 0xFFF6FADB);
            }
        }
        g.fill(73, 60, 74, 94, 0x6CDBFCFA);
        g.fill(74, 61, 77, 63, 0x4CD0FBFD);
        g.fill(124, 72, 127, 95, 0x4E0E2B3F);
        g.fill(83, 61, 106, 62, 0x4FC8EEF2);
    }

    private static float ramp(float phase, float begin, float end) {
        return Math.clamp((phase - begin) / (end - begin), 0, 1);
    }
}
