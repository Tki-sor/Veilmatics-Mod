package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import mezz.jei.api.gui.drawable.IDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/// Tabs read as operations (bath, plunger, wheel, flame...) at 16 pixels. The actual
/// machine item remains in the crafting-station slot, with its own JEI actions.
final class ProcessStamps {
    private static final Identifier STAMPS = ProcessArt.texture("stamps");

    private ProcessStamps() {}

    static IDrawable forMachine(MachineRecipe.Machine machine) {
        return new Mark(switch (machine) {
            case ELECTROLYSIS -> 0;
            case ASSEMBLY -> 1;
            case PRESS -> 2;
            case ALLOYING -> 3;
            case WASHING -> 4;
            case PUMPING -> 5;
            case INFUSION -> 6;
            case RESONANCE -> 7;
            case CELL_POWER -> 8;
            case STEAM_POWER -> 9;
            case LAVA_BUCKETING -> 10;
            case CONDENSING -> 11;
            case MINING -> 12;
            case CONVEYING -> 13;
        });
    }

    private record Mark(int column) implements IDrawable {
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.blit(GuiPipeline.TEXTURED, STAMPS, x, y, column * 16, 0, 16, 16, 224, 16);
        }
    }
}
