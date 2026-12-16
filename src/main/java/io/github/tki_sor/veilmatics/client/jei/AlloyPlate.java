package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class AlloyPlate extends ProcessPlate {
    private final int count, ticks;
    private final boolean quench, electric;
    private final Component single, rate, total;

    AlloyPlate(MachineRecipe recipe) {
        super(recipe, null, new Dial(156, 41, 17));
        count = recipe.outputs().getFirst().count();
        quench = stats.kind() == ProcessStats.Power.WATER;
        electric = stats.kind() == ProcessStats.Power.GRID_IN;
        ticks = stats.ticks() / count;
        single = Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks)));
        rate = Component.literal(ProcessStats.Rate.at(ticks, 100).items(1));
        total = text("alloy.batch", rates().duration(), count);
    }

    static Identifier background(MachineRecipe recipe) {
        return texture(switch (recipe.stats().kind()) {
            case WATER -> "alloy_cooling";
            case GRID_IN -> "alloy_coil";
            default -> "alloy";
        });
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        Metalwork.materials(builder, recipe);
        if (recipe.kept().isEmpty()) {
            builder.addSlot(INPUT, 34, 31).addItemStacks(recipe.inputs().getLast().displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(recipe.conditions()));
        } else {
            boolean quench = !recipe.liquids().isEmpty();
            builder.addSlot(CRAFTING_STATION, 34, 31).addItemStacks(recipe.kept().getFirst().displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text(quench ? "alloy.jacket" : "alloy.coil")));
            if (quench) {
                ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "quench", 43, 58, 16, 16)
                        .addRichTooltipCallback(ProcessLayout.hint(text("alloy.coolant")));
            }
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        double t = frame.phase(), batch = t * count;
        int done = Math.min(count - 1, (int) batch);
        double fraction = batch - done;
        int index = (int) (fraction * 48);
        Transmission.belt(g, quench ? 31 : 29, 77, 40, index, false);
        Transmission.belt(g, quench ? 158 : 135, 77, quench ? 17 : 40, index, false);
        if (!electric) {
            Metalwork.part(g, 86, 43, (index & 7) * 32, 33, 32, 28);
            if (!quench) {
                for (int i = 0; i < count; i++) {
                    int x = 72 + i * 16;
                    int active = i < done ? 0 : i == done ? (int)Math.ceil(12 * (1 - fraction)) : 12;
                    if (active > 0) g.fill(x, 89, x + active, 94, i == done ? GOLD : 0xFFBA6436);
                }
            }
        } else {
            int phase = index % 4;
            for (int x = 75; x <= 120; x += 45) {
                g.fill(x, 47 + phase * 6, x + 10, 49 + phase * 6, PAPER);
                g.fill(x + 12, 50 + phase * 6, x + 14, 52 + phase * 6, GOLD);
            }
        }
        double entry = Math.min(1, fraction / .2);
        double exit = Math.max(0, (fraction - .75) * 4);
        int x = (int) Math.round((quench ? 70 : 40) * (1 - entry) + 102 * entry + 65 * exit);
        Metalwork.blank(g, x, fraction < .25 || fraction > .87 ? 4 : fraction < .41 ? 3 : 2);
        if (quench && fraction > .77) {
            Metalwork.part(g, 122, 46, 32 * (index & 7), 65, 32, 23);
            g.fill(124, 71, 153, 73, WATER);
        }
        Metalwork.clock(g, 156, t);
        ProcessArt.text(g, perMinute() ? rate : single, 156, 60, 41, PAPER);
        if (electric) {
            ProcessArt.text(g, rates().power(), 42, 51, 46, GOLD);
            ProcessArt.text(g, rates().energy(), 102, 101, 54, PAPER);
        } else if (quench) {
            ProcessArt.text(g, Component.literal(EngineeringUnits.volume(recipe.liquids().getFirst().millibuckets())),
                    47, 99, 45, WATER);
        } else {
            ProcessArt.text(g, total, 102, 102, 83, GOLD);
        }
    }

    @Override boolean readout(double x, double y) {
        return x >= 135 && x < 177 && y >= 58 && y < 70;
    }

    @Override String step(double phase) {
        double pass = phase * count % 1;
        return pass < .2 ? "charge" : pass < .75 ? "heat" : quench ? "quench" : "eject";
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x >= 62 && x < 142 && y > 26) {
            tip.add(text("alloy.per_plate", single));
            if (electric) tip.add(text("alloy.draw", rates().energy(), rates().power()));
            else if (quench) tip.add(text("alloy.coolant"));
            else tip.add(total);
        }
    }
}
