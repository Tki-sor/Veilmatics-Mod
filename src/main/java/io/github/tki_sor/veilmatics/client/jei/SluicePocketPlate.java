package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.RecoverySluiceBlock;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// A two-mat example. The two extra grains fall into separate pockets, not the
/// table's ordinary output. This is also how the transaction publishes them.
final class SluicePocketPlate extends ProcessPlate {
    private static final int[][] POCKETS = {{92, 58}, {130, 76}};
    private static final int STREAM = 0xff34738a;
    private boolean shut;

    static MachineRecipe recipe(boolean iron) {
        var primary = iron ? Items.IRON_NUGGET : Items.COPPER_NUGGET;
        var trace = iron ? Items.COPPER_NUGGET : Items.IRON_NUGGET;
        return MachineRecipes.card(Machine.MINING, iron ? "sluice_iron" : "sluice_copper", "sluice.two",
                List.of(stack(Port.REAR, iron ? CRUSHED_IRON.get() : CRUSHED_COPPER.get(), 1)),
                List.of(stack(Port.FRONT, RIFFLE_TABLE_ITEM.get(), 1), stack(Port.BOTTOM, RECOVERY_SLUICE_ITEM.get(), 2)),
                List.of(stack(Port.FRONT, primary, RiffleBlock.RICH), stack(Port.RIGHT, trace, RiffleBlock.TAIL),
                        stack(Port.BOTTOM, trace, 1), stack(Port.BOTTOM, trace, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, RiffleBlock.WORK_J, RiffleBlock.CYCLE, 0),
                List.of(MachineRecipes.waterInput(RiffleBlock.WASH_MB + 2 * RecoverySluiceBlock.RINSE_MB)),
                text("sluice.catch"), text("sluice.blocked"));
    }
    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        ProcessIndicators.stack(b, INPUT, r.inputs().getFirst(), 11, 28);
        ProcessLayout.liquid(b, r.liquids().getFirst(), bucket, "riffle.inlet", 10, 53, 14, 28);
        ProcessIndicators.retained(b, r.kept().get(0), 10, 94, text("sluice.head"));
        ProcessIndicators.retained(b, r.kept().get(1), 34, 94, text("sluice.catch"));
        ProcessIndicators.stack(b, OUTPUT, r.outputs().get(0), 181, 25);
        ProcessIndicators.stack(b, OUTPUT, r.outputs().get(1), 181, 48);
        for (int i = 0; i < 2; ++i)
            ProcessIndicators.stack(b, OUTPUT, r.outputs().get(2+i), POCKETS[i][0], POCKETS[i][1], text("sluice.pocket"));
    }
    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        // The shaking deck has two separate metal chutes above the water circuit.
        g.fill(34, 39, 74, 73, INK);
        g.fill(37, 42, 71, 69, 0xff395461);
        for (int x = 39; x < 67; x += 5) g.fill(x, 44, x+2, 64, 0xff769198);
        g.fill(65, 29, 175, 32, 0xff85999e);
        g.fill(63, 31, 66, 41, 0xff85999e);
        g.fill(73, 46, 163, 48, 0xff936243);
        g.fill(161, 47, 164, 56, 0xff936243);
        g.fill(162, 54, 177, 57, 0xff936243);
        // A wide channel turning downstream, with a visible pickup below each grate.
        g.fill(27, 65, 37, 68, STREAM);
        g.fill(73, 49, 115, 57, INK); g.fill(75, 51, 114, 55, STREAM);
        g.fill(107, 49, 115, 72, INK); g.fill(109, 51, 113, 72, STREAM);
        g.fill(107, 68, 152, 75, INK); g.fill(109, 70, 151, 73, STREAM);
        for (int x = 94; x <= 102; x += 3) g.fill(x, 49, x+1, 57, SILVER);
        for (int x = 132; x <= 140; x += 3) g.fill(x, 68, x+1, 75, SILVER);
        for (var pt : POCKETS) CrusherGauge.socket(g, pt[0], pt[1], GOLD);
        CrusherGauge.socket(g, 181, 25, SILVER); CrusherGauge.socket(g, 181, 48, GOLD);
    }
    SluicePocketPlate(MachineRecipe r) { super(r, null, new Track(73, 113, 106)); }
    @Override int keyAt(double x, double y) {
        return inside(x,y,120,76,9,12) ? 0 : -1;
    }
    @Override void pressKey(int key) {
        if (key == 0) { shut = !shut; preview().load(shut ? 0 : 100, now()); }
    }
    @Override Component stage(double p) { return text(shut ? "sluice.blocked" : p < .65 ? "riffle.float" : "sluice.pocket"); }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        if (keyAt(x,y)==0) tip.add(text(shut ? "crusher.open" : "crusher.close"));
        else if (inside(x,y,74,48,79,46)) tip.add(text("sluice.catch"));
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f) {
        float t = shut ? 0 : f.phase();
        for (int i=0;i<5&&!shut;i++) {
            float p=(t + i*.2f)%1;
            float distance=p*79;
            int x=distance<35?73+(int)distance:distance<53?110:110+(int)(distance-53);
            int y=distance<35?53:distance<53?53+(int)(distance-35):71;
            g.fill(x,y,x+2,y+1,0xff9dd4d1);
        }
        g.fill(121,77,128,88,shut?RED:0xff4d7368);
        g.fill(123,shut?82:78,126,shut?84:82,shut?INK:MINT);
        ProcessArt.text(g,rates().power(),89,99,44,GOLD);
        ProcessArt.text(g,rates().duration(),143,99,44,SILVER);
        ProcessIndicators.rail(g,73,113,106,t,shut?RED:MINT);
    }
}
