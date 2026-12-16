package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch.PIPE_JOIN;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.client.process.Transmission.Charge;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluids;

/// A commissioning diagram, not a timed production recipe. Both sample vessels start with one bucket.
/// Closing the link isolates the hot feed from the water inlet, even with no water in the pipe.
final class PrimerPlate extends ProcessPlate {
    static final int PREVIEW_TICKS = 120;
    private static final int LEFT = 34, RIGHT = 157, RUN = RIGHT - LEFT, SLUG = 50;
    private static final int COOL = 42, HOT = 94;
    private static final int ALERT = 0xFFFF9974;
    private static final Identifier PARTS = texture("primer_parts");
    private static final Component[] VOLUME = IntStream.rangeClosed(0, SLUG)
            .mapToObj(i -> Component.literal(EngineeringUnits.volume(i * BUCKET_MB / SLUG))).toArray(Component[]::new);
    private static final Component WATER_NOTE = text("primer.cool", EngineeringUnits.volume(QUENCH_MB),
            BUCKET_MB / QUENCH_MB);
    private static final Component HOT_NOTE = text("primer.hot", EngineeringUnits.volume(QUENCH_LAVA_MB));
    private static final ServiceTag ARCH = Route.ARCH.at(67,63,text("arch.link"));
    private static final List<ServiceTag> CLOSED = List.of(ARCH, Route.STONE.at(183, 65, text("primer.sealed")));
    private static final List<ServiceTag> OPEN = List.of(ARCH, Route.STONE.at(183, 65, text("primer.outside")));

    PrimerPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(46, 114, 95));
    }

    @Override List<ServiceTag> tags() { return latched() ? OPEN : CLOSED; }
    @Override void follow(ServiceTag tag) {
        int sources = latched() ? 1 : 3;
        MachineBook.open(tag.route().target, page -> page.selectSupplies(sources));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessLayout.medium(builder, Fluids.WATER, bucket, "first_fill", 11, 30, 18, 22, WATER_NOTE);
        ProcessLayout.medium(builder, Fluids.LAVA, bucket, "heat_core", 11, 82, 18, 22, HOT_NOTE, text("primer.isolate"));
        SurgePlate.fitting(builder, recipe.kept().getFirst(), 48, 61, text("primer.rule"), text("primer.disconnect"));
    }

    @Override Switch switchAt(double x, double y) {
        return x >= 79 && x < 152 && y >= 51 && y < 86 ? PIPE_JOIN : Switch.NONE;
    }

    @Override Component inspectionLabel(double phase) {
        return Component.literal(Math.round(phase * 100) + "%");
    }

    @Override String step(double phase) {
        if (phase < .055) return "primer_try";
        if (phase < .395) return "primer_cool";
        if (latched()) return "primer_block";
        return phase < .82 ? "primer_hot" : "primer_ready";
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        drawRun(g, false, Charge.through(frame.ramp(.055F, .395F), RUN, SLUG));
        drawRun(g, true, latched() ? Charge.EMPTY : Charge.through(frame.ramp(.47F, .82F), RUN, SLUG));
        if (latched()) {
            Charge.EMPTY.vertical(g, 100, COOL, HOT, 0);
            part(g, LEFT + 6, HOT - 6, 0, 71, 13, 12);
        } else {
            Charge.EMPTY.vertical(g, 100, COOL, 53, 0);
            Charge.EMPTY.vertical(g, 100, 84, HOT, 0);
        }
        Transmission.joint(g, 100, COOL);
        Transmission.joint(g, 100, HOT);
        part(g, 84, 52, (latched() ? 32 : 0) + (highlighting(PIPE_JOIN) ? 64 : 0), 0, 32, 32);
        int route = highlighting(PIPE_JOIN) ? PAPER : latched() ? ALERT : MINT;
        ProcessArt.text(g, text(latched() ? "primer.shared" : "primer.separate"), 135, 59, 31, route);
        ProcessArt.text(g, text(latched() ? "primer.refused" : "primer.pass"), 135, 71, 31, route);
        ProcessArt.text(g, text("primer.inlet"), 71, 24, 56, WATER);
        ProcessArt.text(g, text("primer.charge"), 131, 24, 37, GOLD);
        g.fill(46, 113, 46 + Math.round(frame.phase() * 95), 115, frame.phase() < .395 ? WATER : latched() ? ALERT : GOLD);
    }

    private void drawRun(GuiGraphicsExtractor g, boolean lava, Charge slug) {
        int center = lava ? HOT : COOL, color = lava ? GOLD : WATER;
        slug.across(g, LEFT, center, RUN, 0, lava);
        Transmission.collar(g, LEFT + 2, center);
        Transmission.collar(g, RIGHT - 2, center);
        int from = SLUG - slug.passed(0);
        int into = slug.passed(RUN);
        int sourceTop = center - 12;
        int drained = Math.round(22F * (SLUG - from) / SLUG);
        if (drained != 0) g.fill(11, sourceTop, 29, sourceTop + drained, 0xFF0E171E);
        int total = lava ? QUENCH_LAVA_MB : CAPACITY_MB;
        int filled = Math.round(22F * into * BUCKET_MB / (total * SLUG));
        if (filled != 0) part(g, 161, center + 9 - filled, lava ? 32 : 0, 33, 31, filled);
        g.fill(12, sourceTop + 2, 13, sourceTop + 9, 0x65E6FBFF);
        g.fill(162, sourceTop, 163, sourceTop + 10, 0x4DE6FBFF);
        ProcessArt.text(g, VOLUME[from], 20, center + 14, 24, from == 0 ? SILVER : color);
        ProcessArt.text(g, VOLUME[into], 176, center + 13, 31, into == 0 ? SILVER : color);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 96);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (switchAt(x, y) == PIPE_JOIN) {
            tip.add(text(latched() ? "primer.close" : "primer.join"));
            tip.add(text("primer.disconnect"));
        } else if (y < 65) {
            tip.add(WATER_NOTE);
            tip.add(text("primer.capacity", EngineeringUnits.volume(CAPACITY_MB)));
        } else {
            tip.add(HOT_NOTE);
            tip.add(text(latched() ? "primer.isolate" : "primer.take"));
        }
    }
}
