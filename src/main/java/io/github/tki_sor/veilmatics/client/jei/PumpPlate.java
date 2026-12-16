package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.client.process.SteamTurbine;

/// The last stroke follows the actual free space. A partly filled receiver does
/// not change the mechanical speed or make a whole bucket appear out of nowhere.
final class PumpPlate extends ProcessPlate {
    private static final List<ServiceTag> PIPE_LINKS = List.of(Route.BUFFER.at(183, 24), Route.BUCKET.at(11, 107));
    private static final List<ServiceTag> PAIL_LINKS = List.of(Route.PIPE.at(11, 107));
    private final boolean pipe;
    private final Shot[] settings = new Shot[5];
    private record Shot(int delivered, Component amount, Component time, Component cost) {
        static Shot at(int percent) {
            int mb = ProcessWater.PUMP_MB * percent / 100;
            return new Shot(mb, Component.literal(EngineeringUnits.volume(mb)),
                    percent == 0 ? text("pump.wait") : Component.literal(EngineeringUnits.duration(
                            Electrical.seconds(ProcessWater.PUMP_TICKS * percent / 100))),
                    Component.literal(EngineeringUnits.energy(mb * Electrical.PUMP_J_PER_MB)));
        }
    }

    PumpPlate(MachineRecipe recipe) {
        super(recipe, new Modes("shaft", "electric"), new Dial(86, 64, 23));
        pipe = !recipe.liquids().isEmpty();
        for (int i = 0; i < settings.length; i++) settings[i] = Shot.at(i * 25);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().getFirst(), 14, 32, text("pump.turn"));
        stack(builder, CRAFTING_STATION, recipe.kept().get(1), 38, 32, text("pump.draw"))
                .setSlotName(ProcessLayout.MODULE);
        if (recipe.liquids().isEmpty()) {
            stack(builder, INPUT, recipe.inputs().getFirst(), 128, 32);
            stack(builder, OUTPUT, recipe.outputs().getFirst(), 173, 46);
        } else {
            retained(builder, recipe.kept().get(2), 128, 32, text("pump.pipe"));
            ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "pipe", 173, 40, 14, 39)
                    .addRichTooltipCallback(ProcessLayout.hint(text("pump.share")));
        }
    }

    @Override List<ServiceTag> tags() { return pipe ? PIPE_LINKS : PAIL_LINKS; }
    @Override boolean regulator(double x, double y) { return pipe && inside(x, y, 126, 103, 74, 18); }
    @Override void adjust(double x, double y) { preview().stroke(demand(x, 131, 61), now()); }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        Shot feed = settings[loadPercent() / 25];
        float p = stalled() ? 0 : frame.phase();
        if (upgraded()) {
            g.fill(11, 27, 33, 53, 0xBD101C22);
            electric(g, 63, 24, 48, Component.literal(EngineeringUnits.power(Electrical.PUMP_W)), false);
            ProcessArt.text(g, feed.cost, 86, 96, 42, GOLD);
        } else {
            ProcessArt.text(g, text("pump.turn"), 80, 24, 70, SILVER);
        }
        SteamTurbine.drawAt(g, 66, 44, p * loadPercent() * .04f);
        if (!stalled()) {
            for (int k = 0; k < 3; k++) {
                int dx = Math.floorMod((int) (p * 30) + k * 10, 30);
                g.fill(12 + dx, 79 + k * 6, 15 + dx, 80 + k * 6, WATER);
            }
        }
        var flow = stalled() ? Transmission.Charge.EMPTY : Transmission.Charge.through(frame.ramp(.28, .95), 64, 22);
        flow.across(g, 109, 55, 63, 0);
        Transmission.collar(g, 113, 55);
        Transmission.collar(g, 168, 55);
        if (pipe) {
            int volume = ProcessWater.CAPACITY_MB - feed.delivered + Math.round(feed.delivered * frame.ramp(.65, .95));
            gauge(g, 173, 40, 39, volume, ProcessWater.CAPACITY_MB, ProcessWater.PUMP_MB);
            detents(g, 131, 110, 61, loadPercent(), adjusting());
        }
        ProcessArt.text(g, feed.amount, 155, 86, 72, WATER);
        ProcessArt.text(g, feed.time, 141, 65, 48, stalled() ? RED : PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings reading) {
        tip.add(text(fast ? "pump.draw" : "pump.turn"));
        tip.add(text("pump.source"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x, y)) {
            tip.add(text("pump.room", settings[loadPercent() / 25].amount));
            tip.add(text("pump.share"));
        } else if (x < 62 && y > 64) tip.add(text("pump.source"));
    }
}
