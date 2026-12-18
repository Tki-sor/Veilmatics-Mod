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
        return switch (machine) {
            case ELECTROLYSIS -> new Mark(0);
            case ASSEMBLY -> new Mark(1);
            case PRESS -> new Mark(2);
            case ALLOYING -> new Mark(3);
            case SHAFT_FIRING, BLAST, CARBONIZATION, GLASSWORKS -> new BlastMark();
            case WASHING, CLAY_WASH -> new Mark(4);
            case PUMPING -> new Mark(5);
            case INFUSION -> new Mark(6);
            case RESONANCE -> new Mark(7);
            case CELL_POWER -> new Mark(8);
            case STEAM_POWER -> new Mark(9);
            case LAVA_BUCKETING -> new Mark(10);
            case CRYSTALLIZING, FORESTRY, PLATING, WATER_EXCHANGE, POLISHING, REFLUX, CONDENSING -> new Mark(11);
            case STONE_WIRE, MINING -> new Mark(12);
            case CONVEYING -> new Mark(13);
            case ANALYSIS -> new AnalysisPlate.Mark();
            case KITTING -> new KittingPlate.Mark();
            case WAREHOUSING -> new Mark("warehouse_mark");
            case THERMAL -> new ThermalPlate.Mark();
            case LUNAR -> new Mark("orb_mark");
            case POWER_GRID -> new Mark("grid_mark");
            case INTERLOCK -> new Mark("interlock_mark");
            case CASTING -> new CastingPlate.Mark();
            case GEARWORK -> new LathePlate.Mark();
            case WIREWORK -> new WirePlate.Mark();
            case SALVAGE -> new SalvagePlate.Mark();
            case RESAW -> new TimberPlate.Mark();
            case ROLLING -> new Mark("rolling_mark");
        };
    }

    private static final class BlastMark implements IDrawable {
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }

        @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x + 1, y + 8, x + 15, y + 15, ProcessArt.INK);
            for (int i = 0; i < 3; i++) {
                int top = y + 1 + i * 3;
                g.fill(x + 4 - i, top, x + 12 + i, top + 3, 0xff34505a);
                g.fill(x + 3 - i, top, x + 13 + i, top + 1, ProcessArt.SILVER);
                g.fill(x + 6, top + 1, x + 9, top + 3, 0xffba623c);
            }
            g.fill(x + 5, y + 11, x + 11, y + 14, ProcessArt.GOLD);
            g.fill(x + 1, y + 11, x + 3, y + 15, ProcessArt.MINT);
            g.fill(x + 13, y + 11, x + 15, y + 15, 0xffba623c);
        }
    }

    private record Mark(Identifier sheet, int u, int width) implements IDrawable {
        Mark(int column) { this(STAMPS, column * 16, 224); }
        Mark(String name) { this(ProcessArt.texture(name), 0, 16); }
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.blit(GuiPipeline.TEXTURED, sheet, x, y, u, 0, 16, 16, width, 16);
        }
    }
}
