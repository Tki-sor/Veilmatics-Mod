package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.GlassRun.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.DrawLedge;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Beyond the fourth roller the cooling dose is unchanged.
final class GlassPlate extends ProcessPlate {
    private final int rollers;
    private final boolean tubing, hooded;
    private final Component waterLabel;
    private static final Component CHARGE = text("glassworks.charge");
    private static final Component MOLD_HELP = text("glassworks.cast");
    private static final Component ROLLER_HELP = text("glassworks.line");

    private static final Component BANDS_HELP = text("glassworks.band_head");

    private static final Component HOOD_HELP = text("glassworks.vented");

    private static boolean hooded(MachineRecipe r) {
        return r.kept().stream().anyMatch(k->k.alternatives().contains(ContentRegistry.COOLING_HOOD_ITEM.get()));
    }

    static List<MachineRecipe> cards() {
        var pages = new java.util.ArrayList<MachineRecipe>();
        pages.add(page(0, false));
        for (int rollers = 1; rollers <= 4; rollers++) {
            pages.add(page(rollers, false));
            pages.add(page(rollers, true));
        }
        // One compact alternative for each product, not a card for every layout.
        pages.add(page(2, false, 2)); pages.add(page(2, true, 2));
        return List.copyOf(pages);
    }

    private static MachineRecipe page(int n, boolean tube) { return page(n,tube,0); }

    private static MachineRecipe page(int n, boolean tube, int hoods) {
        boolean rolling = n > 0;
        var sand = stack(Port.REAR, Items.SAND, SAND);
        var flux = stack(Port.RIGHT, Items.CALCITE, 1);
        var roll = stack(Port.FRONT, ContentRegistry.ANNEALING_ROLL_ITEM.get(), Math.max(1, n));
        var rig=new java.util.ArrayList<MachineRecipe.Stack>();
        if (rolling) rig.add(roll);
        if (tube) rig.add(stack(Port.LEFT,ContentRegistry.WINDING_HEAD_ITEM.get(),1));
        if (hoods>0) rig.add(stack(Port.TOP,ContentRegistry.COOLING_HOOD_ITEM.get(),hoods));
        return MachineRecipes.card(Machine.GLASSWORKS, (tube ? "tube_" + n : rolling ? "roll_" + n : "mold")+(hoods>0?"_vented":""),
                tube ? "glassworks.tubes" : rolling ? "glassworks.sheet" : "glassworks.block",
                tube ? List.of(sand, flux, stack(Port.LEFT, ContentRegistry.COPPER_STRIP.get(), BANDS)) : List.of(sand, flux),
                List.copyOf(rig),
                List.of(stack(Port.FRONT, tube ? ContentRegistry.FLUID_PIPE_ITEM.get() : rolling ? ContentRegistry.SILICA_PLATE.get() : Items.GLASS,
                        tube ? PIPES : rolling ? PLATES : BLOCKS)),
                new ProcessStats(ProcessStats.Power.GRID_IN, WORK_J, CYCLE, 0),
                rolling ? List.of(MachineRecipes.waterInput(water(n+hoods))) : List.of(),
                CHARGE, hoods>0 ? HOOD_HELP : tube ? BANDS_HELP : rolling ? ROLLER_HELP : MOLD_HELP);
    }

    private static int inlet(boolean rolling) { return rolling ? 41 : 26; }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        boolean rolling = !r.kept().isEmpty();
        int x = inlet(rolling);
        ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, r.inputs().getFirst(), x, 33);
        ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, r.inputs().get(1), x, 73, CHARGE);
        ProcessIndicators.stack(b, RecipeIngredientRole.OUTPUT, r.outputs().getFirst(), 175, 52,
                r.inputs().size() == 3 ? BANDS_HELP : rolling ? ROLLER_HELP : MOLD_HELP);
        if (r.inputs().size() == 3) {
            ProcessIndicators.stack(b, RecipeIngredientRole.INPUT, r.inputs().get(2), 145, 77, BANDS_HELP);
            ProcessIndicators.retained(b, r.kept().get(1), 145, 28, BANDS_HELP);
        }
        if (!rolling) return;
        ProcessIndicators.retained(b, r.kept().getFirst(), 109, 76, ROLLER_HELP);
        if (hooded(r)) ProcessIndicators.retained(b, r.kept().getLast(), 85, 76, HOOD_HELP);
        ProcessLayout.liquid(b, r.liquids().getFirst(), bucket, "glassworks.inlet", 10, 31, 14, 54)
                .addRichTooltipCallback(ProcessLayout.hint(text("glassworks.spray")));
    }

    GlassPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(67, 110, 122));
        rollers = recipe.kept().isEmpty() ? 0 : recipe.kept().getFirst().count();
        tubing = recipe.inputs().size() == 3;
        hooded = hooded(recipe);
        waterLabel = Component.literal(EngineeringUnits.volume(rollers==0?0:recipe.liquids().getFirst().millibuckets()));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        boolean rolling = !r.kept().isEmpty();
        int x = inlet(rolling);
        g.fill(0, 19, 204, 122, 0xff172e37);
        g.fill(x+17, 39, 69, 42, 0xff728e97);
        g.fill(x+17, 78, 69, 81, 0xff7b8e8d);
        g.fill(66, 41, 69, 79, 0xff536e7b);
        g.fill(69, 53, 76, 56, 0xff72a5a7);
        if (rolling) {
            g.fill(14, 81, 20, 99, INK);
            g.fill(17, 93, 119, 99, INK);
            g.fill(16, 81, 18, 97, 0xff5399b2);
            g.fill(18, 95, 118, 97, 0xff5399b2);
            g.fill(7, 28, 27, 88, INK);
            g.fill(9, 30, 25, 86, 0xff2c4956);
            for (int y = 31; y <= 85; y += 9) g.fill(24, y, y == 58 ? 32 : 28, y+1, y == 58 ? WATER : SILVER);
            CrusherGauge.socket(g, 109, 76, WATER);
            if (hooded(r)) CrusherGauge.socket(g,85,76,SILVER);
        }
        if (r.inputs().size() == 3) {
            CrusherGauge.socket(g, 145, 28, GOLD);
            CrusherGauge.socket(g, 145, 77, GOLD);
        }
        g.fill(138, 57, 174, 64, INK);
        CrusherGauge.socket(g, x, 33, SILVER);
        CrusherGauge.socket(g, x, 73, GOLD);
        CrusherGauge.socket(g, 175, 52, MINT);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t = frame.phase();
        int left = 76;
        DrawLedge.draw(g, left, 44, rollers, t, true, t * CYCLE);
        if (hooded) {
            // Section through the vents: open below for the moving strip, neck above.
            for (int bay=0;bay<2;bay++) {
                int x=left+26+bay*20;
                g.fill(x+1,49,x+15,52,0xff638089); g.fill(x+3,47,x+13,50,0xff4e6973);
                g.fill(x+6,44,x+10,48,0xff5d737a); g.fill(x+6,44,x+10,45,0xffb48860);
                g.fill(x+1,51,x+2,63,0xff70838a); g.fill(x+14,51,x+15,63,0xff455f6b);
            }
        }
        if (tubing) DrawLedge.band(g, left, 44, t);
        int start = left + 65, edge = start + Math.round((167 - start) * t);
        if (edge > start) g.fill(start, 59, edge, 62, MINT);
        for (int i = 0; i < 5; i++) g.fill(168-i, 59-i, 170-i, 62+i, t >= .92f ? MINT : SILVER);
        if (rollers > 0) {
            ProcessArt.text(g, waterLabel, 31, 105, 55, WATER);
            int drop = 18 + Math.round(95 * t);
            g.fill(drop,95,drop+3,97,WATER);
        }
        ProcessIndicators.electric(g, left + 2, 28, 57, rates().power(), false);
        ProcessArt.text(g, rates().duration(), tubing ? 183 : 171, 81, tubing ? 34 : 48, SILVER);
        ProcessIndicators.rail(g, 67, 110, 122, t, MINT);
    }

    @Override Component stage(double p) {
        return text(p < .28 ? "glassworks.melt" : rollers == 0 ? "glassworks.block"
                : p < .77 ? "glassworks.draw" : tubing ? "glassworks.band" : "glassworks.cut");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (hooded && inside(x,y,100,43,41,11)) tip.add(HOOD_HELP);
        else if (inside(x, y, 73, 37, 74, 34)) tip.add(tubing ? BANDS_HELP : rollers > 0 ? ROLLER_HELP : MOLD_HELP);
        else if (rollers > 0 && inside(x, y, 8, 91, 105, 9)) tip.add(text("glassworks.spray"));
    }
}
