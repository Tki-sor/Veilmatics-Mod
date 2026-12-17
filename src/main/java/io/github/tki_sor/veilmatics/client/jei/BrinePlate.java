package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.BrineCutaway;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import static io.github.tki_sor.veilmatics.server.CrystalPanBlock.*;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// The charge is a by-product of a successful lean lift. Do not show
/// water, a raw ore or a bucket as a second ingredient in the pan.
final class BrinePlate extends ProcessPlate {
    private final boolean copper;
    private final Component yield;

    static MachineRecipe recipe(boolean copper) {
        String ore = copper ? "copper" : "iron";
        int kind = copper ? COPPER : IRON;
        return card(Machine.MINING, "pan_" + ore, "brine." + ore, List.of(),
                List.of(stack(REAR, ContentRegistry.POWERED_MINE_ITEM.get(), 1),
                        stack(BOTTOM, ContentRegistry.HYDRO_HOIST_ITEM.get(), 1),
                        new MachineRecipe.Stack(TOP, List.of(ContentRegistry.CRYSTAL_PAN_ITEM.get(), ContentRegistry.BRINE_WORKS_ITEM.get()), 1)),
                List.of(stack(FRONT, copper ? Items.AMETHYST_SHARD : Items.QUARTZ, yieldSize(kind))),
                new ProcessStats(ProcessStats.Power.GRID_IN, COST, CYCLE, 0),
                text("brine.mine"), text("brine.charge"), text("brine.separate"));
    }

    BrinePlate(MachineRecipe recipe) {
        super(recipe, null, new Track(74, 108, 69));
        copper = recipe.outputs().getFirst().alternatives().getFirst() == Items.AMETHYST_SHARD;
        yield = Component.literal(ProcessStats.Rate.at(CYCLE, 100).items(yieldSize(copper ? COPPER : IRON)));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        BrineCutaway.frame(g);
        socket(g, 9, 40, SILVER);
        socket(g, 31, 40, SILVER);
        socket(g, 135, 76, GOLD);
        socket(g, 175, 48, MINT);
        g.fill(9, 61, 48, 72, 0xff43545a);
        g.fill(12, 72, 45, 80, 0xff37474c);
        g.fill(15, 80, 42, 86, 0xff273741);
        g.fill(16, 58, 23, 83, INK);
        g.fill(37, 58, 41, 68, 0xff916145);
        g.fill(21, 65, 39, 68, 0xff916145);
        g.fill(24, 65, 39, 66, 0xffd58f58);
        g.fill(17, 58, 20, 77, 0xff698082);
    }

    private static void socket(GuiGraphicsExtractor g, int x, int y, int line) {
        g.fill(x-2, y-2, x+18, y+18, INK);
        g.fill(x, y+17, x+16, y+18, line);
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        ProcessIndicators.retained(b, r.kept().get(0), 9, 40, text("brine.mine"));
        ProcessIndicators.retained(b, r.kept().get(1), 31, 40, text("brine.charge"));
        ProcessIndicators.retained(b, r.kept().get(2), 135, 76, text("brine.separate"));
        ProcessIndicators.stack(b, OUTPUT, r.outputs().getFirst(), 175, 48);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t = frame.phase();
        BrineCutaway.layer(g, 1, copper, t, true, false);
        ProcessArt.text(g, text("brine.empty"), 28, 24, 49, SILVER);
        ProcessArt.text(g, text("brine.one"), 106, 24, 78, WATER);
        ProcessArt.text(g, yield, 177, 72, 46, MINT);
        ProcessArt.text(g, rates().power(), 41, 104, 56, GOLD);
        ProcessArt.text(g, rates().duration(), 173, 104, 46, PAPER);
        ProcessIndicators.rail(g, 74, 108, 69, t, MINT);
    }

    @Override Component stage(double p) {
        return text(p < .23 ? "brine.feed" : p < .88 ? "brine.grow" : "brine.take");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (inside(x, y, 6, 20, 48, 75)) tip.add(text("brine.mine"));
        if (inside(x, y, 57, 20, 94, 74)) {
            tip.add(text("brine.charge"));
            tip.add(Component.translatable(KEY + "stopped"));
        }
        if (inside(x, y, 151, 20, 48, 74)) tip.add(text("brine.separate"));
        if (y >= 98) tip.add(text("brine.per", rates().energy()));
    }
}
