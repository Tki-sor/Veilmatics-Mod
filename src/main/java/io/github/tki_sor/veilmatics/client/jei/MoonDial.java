package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;

/// A charged cell has eight visible wells. The sky and water wheel feed those
/// wells, the generator drains its own energy store after the empty shell returns.
final class MoonDial {
    private MoonDial() {}

    static void cell(GuiGraphicsExtractor g, double fraction, boolean outgoing) {
        int lit = Math.clamp((int) Math.floor(fraction * 8 + 1e-5), 0, 8);
        g.fill(74,53,130,72,INK);
        for (int i = 0; i < 8; i++) {
            int x = 75 + 7 * i;
            g.fill(x,55,x+5,70,0xFF213E51);
            if (i < lit) {
                g.fill(x,55,x+5,70,outgoing ? 0xFF9E623B : 0xFF67559E);
                g.fill(x+1,56,x+4,68,outgoing ? GOLD : 0xFFCBB6F6);
                g.fill(x+1,56,x+4,58,PAPER);
            }
        }
        g.fill(78,52,123,53,0xFF8FA8AC);
        g.fill(130,58,133,66,GOLD);
    }

    static void orbit(GuiGraphicsExtractor g, double phase, int x, int y, int radius, boolean selected) {
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.TAU / 24;
            int a = x + (int) Math.round(Math.sin(angle) * radius);
            int b = y - (int) Math.round(Math.cos(angle) * radius);
            g.fill(a-1,b-1,a+1,b+1,MoonCycle.open(i*1000) ? 0xFF9280BF : 0xFF49656A);
        }
        double angle = phase * Math.TAU;
        int a = x + (int) Math.round(Math.sin(angle) * radius);
        int b = y - (int) Math.round(Math.cos(angle) * radius);
        g.fill(a-3,b-2,a+3,b+2,selected ? MINT : GOLD);
        g.fill(a-2,b-3,a+2,b+3,selected ? MINT : GOLD);
        g.fill(a-1,b-2,a+1,b,PAPER);
    }
}
