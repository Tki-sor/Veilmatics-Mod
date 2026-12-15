package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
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
import net.minecraft.world.level.material.Fluids;

/// One charge always produces the same energy. Load changes the rate, never the
/// capacity of the winding. The flywheel, fire and gauge have one shared time base.
final class SteamPlate extends ProcessPlate {
    private static final int WATER_MB = ProcessWater.STEAM_MB;
    private static final List<ServiceTag> OPEN = List.of(Route.PIPE.at(44, 23));
    private static final List<ServiceTag> RETURN = List.of(Route.PIPE.at(44, 23), Route.JACKET.at(126, 91));
    private static final Component PRIME = Component.literal(EngineeringUnits.volume(WATER_MB));
    private static final Component DRY = text("cell.dry");
    private static final Component IDLE = text("steam.idle");
    private static final Component NO_FLOW = Component.literal(EngineeringUnits.flowPerMinute(0));

    private record Duty(Component power, Component time, Component makeup, Component fuel) {
        static Duty at(int ticks, int percent) {
            var rate = ProcessStats.Rate.at(ticks, percent);
            double watts = Electrical.STEAM_W * percent / 100.0;
            double seconds = watts > 0 ? Electrical.STEAM_BATCH_J / watts : 0;
            return new Duty(Component.literal(EngineeringUnits.power(watts)),
                    watts == 0 ? IDLE : Component.literal(EngineeringUnits.duration(seconds)),
                    Component.literal(rate.flow(WATER_MB)), Component.literal(rate.items(1)));
        }
    }

    private final Duty[] loads = new Duty[5];

    SteamPlate(MachineRecipe recipe) {
        super(recipe, new Modes("open", "loop"), new Track(141, 85, 55));
        for (int i = 0; i <= 4; i++) loads[i] = Duty.at(stats.ticks(), i * 25);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        stack(builder, INPUT, recipe.inputs().getFirst(), 12, 86, text("steam.fuel", EngineeringUnits.energy(Electrical.STEAM_BATCH_J)));
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "feed", 13, 42, 14, 21)
                .addRichTooltipCallback(ProcessLayout.hint(text("steam.water"), text("steam.recycle")));
        stack(builder, CRAFTING_STATION, recipe.kept().getFirst(), 108, 92, text("steam.return"))
                .setSlotName(ProcessLayout.MODULE);
        ProcessLayout.medium(builder, Fluids.WATER, bucket, "coolant", 95, 94, 10, 11, text("steam.contact"));
    }

    @Override List<ServiceTag> tags() { return upgraded() ? RETURN : OPEN; }
    @Override List<CycleSection> sections() { return upgraded() ? CycleSection.LOOP : CycleSection.OPEN; }
    @Override int loadPercent() { return dry() ? 0 : super.loadPercent(); }
    @Override Switch switchAt(double x, double y) {
        return inside(x, y, 26, 24, 18, 18) ? Switch.STEAM_BUCKET : Switch.NONE;
    }
    @Override boolean regulator(double x, double y) { return inside(x, y, 137, 105, 64, 16); }
    @Override void adjust(double x, double y) { preview().load(demand(x, 141, 55), now()); }
    @Override boolean readout(double x, double y) {
        return inside(x, y, 140, 22, 60, 16) || inside(x, y, 140, 71, 60, 11)
                || inside(x, y, 3, 65, 39, 15) || inside(x, y, 3, 105, 39, 13);
    }

    private Duty current() { return loads[Math.clamp((loadPercent() + 12) / 25, 0, 4)]; }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        Duty duty = current();
        boolean running = !stalled();
        float p = running ? frame.phase() : 0;
        int available = portions() < 0 ? ProcessWater.CAPACITY_MB : portions() * WATER_MB;
        float draw = running ? frame.ramp(0, .07) : 0;
        float recycled = upgraded() && running ? frame.ramp(.68, 1) : 0;
        gauge(g, 13, 42, 21, available - Math.round(WATER_MB * (draw - recycled)), ProcessWater.CAPACITY_MB, WATER_MB);
        lever(g, 27, 25, portions() >= 0, highlighting(Switch.STEAM_BUCKET));
        ProcessArt.text(g, perMinute() ? upgraded() ? NO_FLOW : duty.makeup : dry() ? DRY : PRIME,
                22, 68, 38, dry() ? RED : WATER);
        var charge = running ? Transmission.Charge.through(draw, 24, 12) : Transmission.Charge.EMPTY;
        charge.across(g, 27, 53, 24, 0);
        Transmission.collar(g, 32, 53);
        Transmission.collar(g, 45, 53);
        if (!dry()) {
            int depth = running ? Math.round(10 + 14 * (draw - frame.ramp(.24, .82))) : 9;
            int k = running ? frame.sprite(5, 8) : 0;
            if (running && p > .11) sprite(g, 51, 76 - depth, 64 * (k % 2), 104 + k / 2 * 36, 35, depth);
            else {
                g.fill(51, 76 - depth, 86, 76, 0xFF225772);
                g.fill(51, 76 - depth, 86, 77 - depth, WATER);
            }
            g.fill(52, 50, 53, 74, 0x6ADFFFFF);
        }
        if (running) {
            if (p > .07 && p < .16) {
                int lump = 30 + Math.round(19 * frame.ramp(.07, .16));
                g.fill(lump, 89, lump + 7, 96, INK);
                g.fill(lump + 1, 90, lump + 5, 92, SILVER);
            }
            SteamTurbine.fire(g, p * 8);
            for (int i = 0; i < 3; i++) {
                int dx = Math.floorMod((int) (p * 96) + i * 16, 48);
                g.fill(66 + dx, 27, 70 + dx, 29, 0xFFDCECEF);
            }
        }
        SteamTurbine.draw(g, p * 4);
        if (upgraded()) {
            int distance = running ? Math.round(frame.ramp(.46, 1) * 80) : 0;
            new Transmission.Charge(distance - 16, distance).vertical(g, 118, 80, 89, 0);
            var water = new Transmission.Charge(80 - distance, 96 - distance);
            water.across(g, 90, 111, 41, 28);
            new Transmission.Charge(distance - 16, distance).vertical(g, 92, 111, 66, 35);
            Transmission.joint(g, 92, 111);
        } else if (running) {
            for (int i = 0; i < 4; i++) {
                int n = Math.floorMod((int) (p * 96) + 6 * i, 24);
                int x = 116 + (int) (4 * Math.sin(n * .45));
                g.fill(x, 83 + n, x + 5, 85 + n, (155 - n * 6) << 24 | 0xCDE3DB);
            }
        }
        if (running) for (int i = 0; i < 6; i++) {
            int y = 43 + frame.sprite(8, 21);
            int x = 147 + i * 4;
            g.fill(x, y, x + 3, y + 1, GOLD);
        }
        electric(g, 144, 26, 51, duty.power, true);
        ProcessArt.text(g, rates().energy(), 169, 73, 48, SILVER);
        ProcessArt.text(g, dry() ? DRY : duty.time, 169, 94, 52, dry() ? RED : running ? PAPER : SILVER);
        if (perMinute()) ProcessArt.text(g, duty.fuel, 22, 107, 39, GOLD);
        rail(g, 141, 85, 55, p, MINT);
        detents(g, 141, 112, 55, super.loadPercent(), adjusting());
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x, y)) {
            var load = current();
            tip.add(text("steam.load", super.loadPercent(), load.power));
            tip.add(text("steam.demand", load.fuel, upgraded() ? NO_FLOW : load.makeup));
            tip.add(text("steam.drag"));
        } else if (switchAt(x, y) == Switch.STEAM_BUCKET) {
            tip.add(text(portions() < 0 ? "cell.limit" : "cell.restore"));
            tip.add(text(upgraded() ? "steam.recycle" : "steam.water"));
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings readings) {
        tip.add(text(fast ? "steam.recycle" : "steam.water"));
        if (fast) {
            tip.add(text("steam.return"));
            tip.add(text("steam.contact"));
        }
        tip.add(text("steam.demand", current().fuel, fast ? NO_FLOW : current().makeup));
    }

    @Override void describeMeasure(ITooltipBuilder tip) {
        tip.add(text("steam.load", super.loadPercent(), current().power));
        tip.add(text("steam.demand", current().fuel, upgraded() ? NO_FLOW : current().makeup));
        tip.add(text("plate.measure"));
    }
}
