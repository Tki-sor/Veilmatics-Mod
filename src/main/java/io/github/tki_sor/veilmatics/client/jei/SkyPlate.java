package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import net.minecraft.client.Minecraft;

final class SkyPlate extends ProcessPlate {
    private static final List<ServiceTag> LINKS = List.of(Route.WHEEL.at(9,93), Route.TUNED.at(30,93));
    SkyPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(66,109,72));
        var level = Minecraft.getInstance().level;
        preview().settingAt(0, level == null ? 18_000 : Math.floorMod(level.getOverworldClockTime(), MoonCycle.DAY));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        stock(builder,recipe,14,56,18);
        stack(builder,OUTPUT,recipe.outputs().getFirst(),174,56);
    }

    int skyTime() { return preview().setting(0, 18_000); }
    private boolean available() { return MoonCycle.open(skyTime()) && !preview().covered(); }

    @Override List<ServiceTag> tags() { return LINKS; }
    @Override boolean regulator(double x, double y) {
        double r = Math.hypot(x - 102, y - 61);
        return r > 24 && r <= 43;
    }
    @Override void adjust(double x, double y) {
        double turns = Math.atan2(x - 102,61 - y) / Math.TAU;
        preview().settingAt(0, Math.floorMod((int) Math.round(turns * MoonCycle.DAY), MoonCycle.DAY));
    }
    @Override Switch switchAt(double x, double y) {
        return inside(x, y, 148, 23, 19, 19) ? Switch.COVER : Switch.NONE;
    }
    @Override boolean stalled() { return !available(); }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        MoonDial.orbit(g, skyTime() / (double) MoonCycle.DAY,102,61,35,adjusting());
        lever(g,150,25,preview().covered(),highlighting(Switch.COVER));
        ProcessArt.text(g, Component.literal(MoonCycle.time(skyTime())), 102, 36, 42, PAPER);
        MoonDial.cell(g,available() ? frame.phase() : 0,false);
        ProcessArt.text(g, text(preview().covered() ? "sky.blocked" : available() ? "sky.live" : "sky.wait"), 102, 76, 58,
                available() ? MINT : RED);
        ProcessArt.text(g, rates().duration(), 181, 79, 36, PAPER);
        ProcessArt.text(g, text("moon.charge",MoonCycle.cellsPerNight()), 172, 104, 55,SILVER);
        rail(g,66,109,72,available() ? frame.phase() : 0, 0xFFC8AFE8);
    }

    @Override String step(double phase) {
        return phase < .125 ? "moon_insert" : phase < .875 ? "moon_fill" : "moon_out";
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x,y)) tip.add(text("sky.clock"));
        else if (switchAt(x,y)==Switch.COVER) tip.add(text(preview().covered() ? "sky.open" : "sky.overcast"));
        if (regulator(x,y) || switchAt(x,y) == Switch.COVER) tip.add(text("infusion.night"));
    }
}
