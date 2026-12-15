package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/// Rotation in physical turns, independent of frame rate. Do not animate at a stopped plant.
public final class SteamTurbine {
    private static final Identifier WHEEL = ProcessArt.texture("turbine");

    private SteamTurbine() {}

    public static void draw(GuiGraphicsExtractor g, float angleTurns) {
        drawAt(g, 97, 33, angleTurns);
    }

    public static void drawAt(GuiGraphicsExtractor g, int x, int y, float angleTurns) {
        int index = Math.floorMod((int) Math.floor(angleTurns * 32), 32);
        g.blit(GuiPipeline.TEXTURED, WHEEL, x, y, (index % 8) * 40, (index / 8) * 40,
                40, 40, 320, 160);
    }

    public static void fire(GuiGraphicsExtractor g, float angleTurns) {
        int index = Math.floorMod((int) Math.floor(angleTurns * 16), 16);
        ProcessArt.sprite(g, 52, 83, 144 + (index % 3) * 36, 28 + (index / 3) * 24, 33, 19);
    }
}
