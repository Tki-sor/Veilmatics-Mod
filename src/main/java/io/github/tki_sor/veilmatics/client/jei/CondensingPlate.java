package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;

/// The ambient stream and hot cauldron are contacts; only internal water is dosed.
/// Two independent valves make all four supported combinations inspectable.
final class CondensingPlate extends ProcessPlate {
    private static final List<ServiceTag> LINKS = List.of(Route.PRIMER.at(109, 94), Route.PIPE.at(108, 27));
    CondensingPlate(MachineRecipe recipe) { super(recipe, null, new Track(125, 59, 33)); }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "quench", 13, 44, 14, 37)
                .addRichTooltipCallback(ProcessLayout.hint(text("condense.options")));
        ProcessLayout.medium(builder, Fluids.LAVA, bucket, "molten", 90, 44, 14, 37, text("condense.hot"));
        stack(builder, OUTPUT, recipe.outputs().getFirst(), 171, 52);
    }

    @Override List<ServiceTag> tags() { return LINKS; }
    @Override Switch switchAt(double x, double y) {
        if (inside(x,y,10,22,20,20)) return Switch.FLUME;
        if (inside(x,y,87,22,20,20)) return Switch.CORE;
        return Switch.NONE;
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        boolean inside = (supplies() & 1) != 0, core = (supplies() & 2) != 0;
        lever(g,13,24,!inside,highlighting(Switch.FLUME));
        lever(g,90,24,!core,highlighting(Switch.CORE));
        int dose = inside ? Math.round(ProcessWater.QUENCH_MB * frame.ramp(.04,.28)) : 0;
        gauge(g, 13, 44, 37, ProcessWater.CAPACITY_MB - dose, ProcessWater.CAPACITY_MB, inside ? ProcessWater.QUENCH_MB : 0);
        vessel(g, 90, 44, 37, 1, 1, 0, true);
        var water = Transmission.Charge.through(frame.ramp(.02,.32), 23, 11);
        water.across(g,27,63,23,0);
        new Transmission.Charge(0, 15).across(g,75,63,15,0,true);
        g.fill(53,54,72,78,INK);
        int height = Math.round(19 * (frame.ramp(.26,.74) - frame.ramp(.81,.96)));
        for (int y = 0; y < height; y += 4) {
            int top = 77 - Math.min(height, y + 4);
            g.fill(54,top,71,77-y,0xFF536976);
            g.fill(55 + y % 7,top,62 + y % 7,top+1,SILVER);
        }
        ProcessArt.text(g, text(inside ? "rock.tank" : "rock.stream"), 23, 89, 39, WATER);
        ProcessArt.text(g, text(core ? "rock.core" : "rock.pot"), 87, 89, 38, GOLD);
        ProcessArt.text(g, Component.literal(EngineeringUnits.volume(inside ? ProcessWater.QUENCH_MB : 0)), 23, 104, 40, SILVER);
        ProcessArt.text(g, text("rock.stays"), 87, 104, 39, SILVER);
        electric(g,140,27,51,rates().power(),false);
        ProcessArt.text(g, rates().energy(), 167, 91, 46, SILVER);
        arrow(g,125,53,frame.phase(), true);
        ProcessArt.text(g,rates().duration(),143,72,34,PAPER);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (switchAt(x,y) == Switch.FLUME) tip.add(text("condense.options"));
        else if (switchAt(x,y) == Switch.CORE) tip.add(text("condense.hot"));
    }
}
