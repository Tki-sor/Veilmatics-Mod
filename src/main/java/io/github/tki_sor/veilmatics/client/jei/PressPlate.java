package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class PressPlate extends ProcessPlate {
    private final boolean preheated, retrofit;
    private final Cadence direct, tuned;

    PressPlate(MachineRecipe recipe) {
        super(recipe, recipe.stats().fasterTicks() != 0 ? new Modes("regular", "fast") : null,
                new Dial(155, 41, 17));
        preheated = heated(recipe);
        retrofit = recipe.stats().fasterTicks() == 0;
        direct = new Cadence(stats, stats.ticks(), retrofit);
        tuned = retrofit ? direct : new Cadence(stats, stats.fasterTicks(), true);
    }

    private record Cadence(Component strokes, Component output, Component work, Component motor) {
        Cadence(ProcessStats stats, int ticks, boolean fast) {
            this(text("press.strikes", stats.amount()),
                    Component.literal(ProcessStats.Rate.at(ticks, 100).items(1)),
                    Component.literal(EngineeringUnits.energy(stats.motorJ(fast))),
                    text("press.equivalent", EngineeringUnits.energy(stats.motorJ(fast)),
                            EngineeringUnits.power(stats.motorJ(fast) / Electrical.seconds(ticks))));
        }
    }

    private static boolean heated(MachineRecipe recipe) {
        String name = recipe.id().getPath();
        return name.endsWith("/hot_iron_ingot") || name.endsWith("/hot_raw_iron");
    }

    static Identifier background(MachineRecipe recipe) {
        return texture(heated(recipe) ? "press_heat" : recipe.kept().isEmpty() ? "press" : "press_cold");
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        Metalwork.materials(builder, recipe);
        boolean required = !recipe.kept().isEmpty();
        var drive = builder.addSlot(CRAFTING_STATION, 34, 31);
        if (!required) drive.setSlotName(ProcessLayout.MODULE);
        drive.addItemStack(ContentRegistry.MOON_STEEL.get().getDefaultInstance())
                .addRichTooltipCallback(ProcessLayout.hint(text(required ? "press.retrofit" : "press.assist")));
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        boolean fast = retrofit || upgraded();
        double t = frame.phase();
        double stroke = t * (stats.amount() + 1);
        double cycle = stroke - Math.floor(stroke);
        int count = Math.min(stats.amount(), (int) stroke);
        int frameId = (int) (t * 64);
        Transmission.belt(g, 29, 77, 40, frameId, fast);
        Transmission.belt(g, 135, 77, 40, frameId, fast);
        if (upgraded() && !retrofit) {
            g.fill(32, 29, 52, 49, INK);
            g.fill(34, 28, 50, 29, MINT);
        }
        double entry = Math.min(1, stroke / .57);
        double exit = Math.max(0, stroke - stats.amount());
        int x = (int) Math.round(38 + 64 * entry + 65 * exit);
        int shape = count == stats.amount() ? 4 : count == 0 && !preheated ? 0 :
                preheated && count < stats.amount() * .66 ? 2 : count < stats.amount() * .6 ? 1 : 3;
        Metalwork.blank(g, x, shape);
        double strike = count == stats.amount() ? 0 : Math.max(0, 1 - Math.abs(cycle - .69) / .31);
        int drop = 5 + (int) Math.round((6 + 7.0 * count / stats.amount()) * strike);
        Metalwork.part(g, 97, 49, 12, 96, 10, drop);
        Metalwork.part(g, 87, 49 + drop, 2, 111, 30, 11);
        Metalwork.part(g, 48, 46, 3 + ((int)(stroke * 8) & 7) * 32, 3, 26, 26);
        if (strike > .78) {
            int color = preheated ? GOLD : PAPER;
            int kick = 2 + (int) (7 * (cycle - .6));
            for (int d : new int[]{-1, 1}) {
                int impact = 102 + (15 + kick) * d;
                g.fill(impact, 71, impact + 2, 72, color);
                g.fill(impact + 3 * d, 68, impact + 3 * d + 1, 70, GOLD);
            }
        }
        for (int i = 0; i < stats.amount(); i++) {
            int sx = 76 + i * 5;
            g.fill(sx, 93, sx + 4, 98, i < count ? (preheated ? GOLD : MINT) : 0xFF32474D);
        }
        Metalwork.clock(g, 155, t);
        Cadence rate = fast ? tuned : direct;
        ProcessArt.text(g, perMinute() ? rate.output : rates().duration(), 155, 60, 42, PAPER);
        ProcessArt.text(g, rate.work, 41, 98, 56, GOLD);
        ProcessArt.text(g, rate.strokes, 102, 105, 61, SILVER);
    }

    @Override boolean readout(double x, double y) {
        return x >= 134 && x < 176 && y >= 58 && y < 72;
    }

    @Override String step(double phase) {
        return phase * (stats.amount() + 1) < stats.amount() ? "strike" : "eject";
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings rates) {
        tip.add(rates.duration());
        tip.add((fast ? tuned : direct).motor);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x < 70 && y > 43) {
            tip.add(text("press.shaft"));
            tip.add((retrofit || upgraded() ? tuned : direct).motor);
        } else if (x >= 70 && x < 134 && y > 26) {
            tip.add(direct.strokes);
            if (preheated) tip.addAll(recipe.conditions());
            tip.add(text("press.eject"));
        }
    }
}
