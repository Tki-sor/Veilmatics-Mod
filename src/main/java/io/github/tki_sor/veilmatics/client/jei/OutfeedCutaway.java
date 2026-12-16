package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.OutfeedTrial.COPPER;
import static io.github.tki_sor.veilmatics.simulation.OutfeedTrial.CYAN;

import io.github.tki_sor.veilmatics.simulation.OutfeedTrial;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// Integer-pixel section through two sliding shoes. The crossover rides
/// back along the rail to a transverse slide and down the opposite rail.
final class OutfeedCutaway {
    private static final Identifier PARTS = texture("outfeed_parts");
    private static final Component[] DIAL = {Component.literal("0"), Component.literal("1"), Component.literal("2")};

    private OutfeedCutaway() {}

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 64, 32);
    }

    static void draw(GuiGraphicsExtractor g, OutfeedTrial.Frame sample, int full, boolean a, boolean b, boolean reload) {
        var load = sample.load();
        if (reload) {
            g.fill(8, 26, 32, 27, GOLD);
            g.fill(8, 84, 32, 85, GOLD);
        }
        // Two real receipt counters: obstruction slats are not extra trays.
        for (int side = CYAN; side <= COPPER; side++) {
            boolean first = side == CYAN;
            int lane = first ? 35 : 76;
            int color = first ? MINT : GOLD;
            boolean shut = (full & side) != 0;
            if (first ? a : b) {
                g.fill(157, lane - 15, 199, lane - 14, PAPER);
                g.fill(157, lane + 14, 199, lane + 15, PAPER);
            }
            if (shut) {
                g.fill(150, lane - 8, 155, lane + 8, INK);
                g.fill(151, lane - 8, 154, lane + 8, 0xFF954233);
                for (int y = lane - 7; y <= lane + 6; y += 4) g.fill(151, y, 154, y + 2, RED);
            } else {
                g.fill(150, lane - 7, 154, lane - 5, color);
                g.fill(150, lane + 5, 154, lane + 7, color);
            }
            int count = load.received(side);
            for (int i = 0; i < count; i++) part(g, 162 + i * 6, lane - 9 - i, 48, 0, 16, 11);
            text(g, DIAL[count], 190, lane - 8, 8, count != 0 ? PAPER : SILVER);
            if ((load.wings() & side) == 0 && !load.crossing()) {
                part(g, 33, first ? 42 : 57, first ? 0 : 24, 17, 24, 13);
            }
        }
        if (load.empty()) return;
        for (int side = CYAN; side <= COPPER; side++) {
            if ((load.wings() & side) == 0) continue;
            boolean first = side == CYAN;
            int lane = first ? 35 : 76;
            double t = sample.stroke();
            int x, y;
            if (load.crossing()) {
                x = 140 - ease(t / .29, 35) + ease((t - .71) / .29, 35);
                y = 111 - lane + ease((t - .29) / .42, 2 * lane - 111);
            } else {
                x = 45 + ease(t, 95);
                y = lane + (first ? 1 : -1) * (13 - ease((x - 59) / 22.0, 13));
            }
            part(g, x - 12, y - 8, first ? 0 : 24, 0, 24, 16);
            part(g, x - 8, y - 6, 48, 0, 16, 11);
            if (load.held()) g.fill(x - 5, y + 6, x + 5, y + 7, RED);
        }
    }

    private static int ease(double phase, int span) {
        double t = Math.clamp(phase, 0, 1);
        return (int)Math.round(t * t * (3 - 2 * t) * span);
    }
}
