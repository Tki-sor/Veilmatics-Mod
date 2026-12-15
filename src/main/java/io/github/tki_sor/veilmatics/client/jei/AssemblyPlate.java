package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.BenchMotion.part;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessLayout.hint;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.INK;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.texture;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluids;

/// The upper shuttle carries the part. Below it the exchange track returns the spent
/// cell, or the cooling bath and chip replace the uninterrupted copper winding.
final class AssemblyPlate extends ProcessPlate {
    private static final Identifier STANDARD = texture("assembly"), THREE = texture("assembly_three"),
            FOUR = texture("assembly_cell");
    private final boolean cell;
    private final int yield;
    private final Component ordinaryRate, boostRate;

    AssemblyPlate(MachineRecipe recipe) {
        super(recipe, cell(recipe) ? null : new Modes("regular", "fast"), new Track(35, 111, 128));
        cell = cell(recipe);
        yield = recipe.outputs().getFirst().count();
        ordinaryRate = rate(stats.ticks());
        boostRate = stats.fasterTicks() > 0 ? rate(stats.fasterTicks()) : ordinaryRate;
    }

    private Component rate(int ticks) {
        return Component.literal(ProcessStats.Rate.at(ticks, 100).items(yield));
    }

    private static boolean cell(MachineRecipe recipe) { return recipe.stats().kind() == ProcessStats.Power.CELL; }

    static Identifier background(MachineRecipe recipe) {
        return cell(recipe) ? FOUR : recipe.inputs().size() == 3 ? THREE : STANDARD;
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < recipe.inputs().size(); i++) {
            var in = builder.addSlot(INPUT, 8, 27 + 26 * i).addItemStacks(recipe.inputs().get(i).displayStacks());
            if (cell(recipe) && i == 2) in.addRichTooltipCallback(hint(text("fit.draw")));
        }
        builder.addSlot(OUTPUT, 180, 53).addItemStacks(recipe.outputs().getFirst().displayStacks());
        if (cell(recipe)) {
            builder.addSlot(CRAFTING_STATION, 94, 85).addItemStacks(recipe.kept().getFirst().displayStacks())
                    .addRichTooltipCallback(hint(text("fit.drive")));
            builder.addSlot(OUTPUT, 180, 85).addItemStacks(recipe.outputs().getLast().displayStacks())
                    .addRichTooltipCallback(hint(text("fit.return")));
        } else {
            builder.addSlot(CRAFTING_STATION, 76, 85).setSlotName(ProcessLayout.MODULE)
                    .addItemStack(ContentRegistry.ARCANE_CHIP.get().getDefaultInstance()).addRichTooltipCallback(hint(text("fit.tuning")));
            ProcessLayout.medium(builder, Fluids.WATER, bucket, "coolant", 112, 87, 17, 11, text("fit.cool"));
        }
    }

    @Override String step(double phase) {
        if (phase < .26) return "fit_feed";
        if (phase < .44) return "fit_clamp";
        return phase < .7 ? "fit_join" : "fit_release";
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float phase = frame.phase();
        int stroke = frame.sprite(7, 12);
        part(g, 47, 26, 17 * stroke, 73, 15, 15);
        part(g, 143, 26, 17 * (11 - stroke), 73, 15, 15);
        int accent = cell ? 0xFFD5B6FE : upgraded() ? MINT : GOLD;
        int width = cell ? 4 : 1;
        int shift = Math.round(57 * frame.ramp(0, .27) + 60 * frame.ramp(.7, .98));
        Transmission.belt(g, 32, 64, 141, shift, upgraded());
        int carriage = 87 - Math.round(18 * (1 - frame.ramp(.18, .38)) + 18 * frame.ramp(.72, .94));
        int extension = Math.round(9 * (frame.ramp(.31, .45) - frame.ramp(.62, .74)));
        int y = 41 + extension;
        g.fill(carriage + 11, 36, carriage + 20, y + 2, INK);
        g.fill(carriage + 12, 36, carriage + 18, y + 1, 0xFF42606A);
        g.fill(carriage + 13, 36, carriage + 15, y + 1, SILVER);
        part(g, carriage, 28, 0, 92, 31, 11);
        int x = 38 + shift;
        int gap = 12 - Math.round(5 * (frame.ramp(.4, .48) - frame.ramp(.6, .68)));
        if (phase < .97) part(g, x, 55, phase < .57 ? 80 : 112, 112, 15, 10);
        part(g, carriage + 12 - gap, y + 3, 52, 92, 7, 11);
        part(g, carriage + 12 + gap, y + 3, 59, 92, 7, 11);
        part(g, carriage + 7, y, 33, 92, 17, 8);
        if (phase >= .46 && phase <= .62) {
            int lit = 1 + Math.round(frame.pulse(6) * 3);
            g.fill(102 - lit, 57, 103 + lit, 58, accent);
            g.fill(102, 57, 103, 58 + lit, PAPER);
        }
        for (int i = 0; i < width; i++) {
            int lx = 102 - width * 3 + 1 + 6 * i;
            g.fill(lx, 75, lx + 4, 77, phase > .58 ? accent : 0xFF475A62);
        }
        if (upgraded()) {
            part(g, 66, 80, 0, 112, 73, 26);
        } else if (cell) {
            int offset = Math.round(127 * phase);
            if (offset < 53 || offset > 81) g.fill(42 + offset, 91, 46 + offset, 94, accent);
        }
        if (!cell) {
            ProcessArt.text(g, rates().power(), 45, 89, 38, accent);
            ProcessArt.text(g, rates().energy(), 159, 89, 36, SILVER);
        }
        BenchMotion.head(g, 35, 111, 129, phase, accent);
        ProcessArt.text(g, rates().duration(), 183, 107, 33, PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings readings) {
        tip.add(text("fit.meter", readings.power(), readings.duration()));
        if (fast) {
            tip.add(text("fit.tuning"));
            tip.add(text("fit.cool"));
        }
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (cell && y >= 82 && y < 103) tip.add(text("fit.draw"));
        else if (!cell && y >= 82 && y < 103 && (x < 66 || x >= 139)) {
            tip.add(text("fit.energy", rates().energy()));
            tip.add(text("fit.lock"));
        } else if ((x > 33 && x < 174 && y > 55 && y < 78) || (x >= 166 && y > 103)) {
            tip.add(text("fit.rate", upgraded() ? boostRate : ordinaryRate));
        }
    }
}
