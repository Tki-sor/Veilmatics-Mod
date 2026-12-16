package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;

/// One route draining a small receiver. The float only limits automatic discharge;
/// a locked outlet never stops the main supply filling this vessel.
final class SurgePlate extends ProcessPlate {
    private static final List<ServiceTag> LINKS = List.of(Route.PIPE.at(71, 73), Route.JACKET.at(132, 73),
            Route.CANOPY.at(132, 22, text("rain.try")));

    SurgePlate(MachineRecipe recipe) { super(recipe, null, new Track(77, 93, 64)); }

    static void fitting(IRecipeLayoutBuilder builder, MachineRecipe.Stack piece, int x, int y, Component... tip) {
        retained(builder, piece, x, y, tip);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        fitting(builder, recipe.kept().getFirst(), 77, 36, text("surge.rule"));
        fitting(builder, recipe.kept().get(1), 111, 36, text("surge.lock"));
    }

    int floorBuckets() { return preview().setting(0, 0); }
    void selectReserve(int floor) { preview().settingAt(0, Math.clamp(floor, 0, ReserveValve.STEPS)); }

    @Override List<ServiceTag> tags() { return LINKS; }
    @Override boolean regulator(double x, double y) { return inside(x, y, 11, 33, 49, 72); }
    @Override void adjust(double x, double y) { selectReserve((int) Math.round((101 - y) / 4)); }
    @Override Switch switchAt(double x, double y) {
        if (inside(x, y, 85, 58, 20, 22)) return Switch.SURGE_LOCK;
        return Switch.NONE;
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int n = Math.min(12, (int) (frame.phase() * 12));
        int stored = ReserveValve.STEPS, machine = ProcessWater.CAPACITY_MB / ProcessWater.BUCKET_MB;
        boolean moving = false;
        for (int second = 1; second <= n; second++) {
            machine = Math.max(0, machine - 1);
            moving = !latched() && machine == 0 && stored > floorBuckets();
            if (moving) { stored--; machine++; }
        }
        g.fill(20, 101 - 4 * stored, 50, 101, 0xFF277791);
        if (stored > 0) g.fill(20, 101 - 4 * stored, 50, 102 - 4 * stored, WATER);
        g.fill(22, 38, 24, 98, 0x4DF9FFFF);
        int floorY = 101 - 4 * floorBuckets();
        for (int i = 0; i <= 16; i++) g.fill(50, 101 - 4 * i, i % 4 == 0 ? 56 : 53, 102 - 4 * i, SILVER);
        g.fill(14, floorY, 50, floorY + 1, GOLD);
        g.fill(11, floorY - 2, 17, floorY + 3, adjusting() ? PAPER : GOLD);
        gauge(g, 165, 45, 49, machine, 4, 1);
        var flow = moving ? Transmission.Charge.through(frame.phase() * 12 - n, 111, 32) : Transmission.Charge.EMPTY;
        flow.across(g, 50, 69, 111, 0);
        for (int x : new int[]{54, 157}) Transmission.collar(g, x, 69);
        lever(g, 88, 62, latched(), highlighting(Switch.SURGE_LOCK));
        ProcessArt.text(g, Component.literal(stored + "/16 B"), 35, 23, 48, WATER);
        ProcessArt.text(g, text("surge.floor", floorBuckets()), 35, 109, 57, GOLD);
        ProcessArt.text(g, Component.literal(machine + "/4 B"), 172, 30, 46, machine > 0 ? WATER : RED);
        ProcessArt.text(g, text(latched() ? "surge.locked" : moving ? "surge.flow" : "surge.ready"), 108, 104, 76,
                latched() ? RED : moving ? MINT : SILVER);
        rail(g, 77, 93, 64, frame.phase(), WATER);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x, y)) tip.add(text("surge.limit", floorBuckets()));
        else if (switchAt(x, y) == Switch.SURGE_LOCK) tip.add(text(latched() ? "surge.unlock" : "surge.hold"));
        tip.add(text("surge.rule"));
    }
}
