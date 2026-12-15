package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch.BELT_BACKUP;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.BeltTrial;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// The two cassettes track one conserved shipment, not a crafting input and output pair.
final class ConveyorPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("line_parts");
    private static final Component[] COUNTS = IntStream.rangeClosed(0, BeltTrial.INGOTS)
            .mapToObj(n -> Component.literal(Integer.toString(n))).toArray(Component[]::new);
    private static final int JAM = 0xFFFFA06D;
    private static final Readings NORMAL = new Readings(false);
    private static final Readings FAST = new Readings(true);

    private record Readings(Component segment, Component first, Component delayed, Component steady,
                            Component interval, Component release) {
        Readings(boolean fast) {
            this(duration(BeltTransfer.stepTicks(fast)), duration(BeltTransfer.firstTicks(BeltTrial.LENGTH, fast)),
                    duration((BeltTrial.RELEASE + 1) * BeltTransfer.stepTicks(fast)),
                    Component.literal(BeltTransfer.itemsPerMinute(fast) + "/min"),
                    duration(2 * BeltTransfer.stepTicks(fast)), duration(BeltTrial.RELEASE * BeltTransfer.stepTicks(fast)));
        }

        private static Component duration(long ticks) {
            return Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks)));
        }
    }

    ConveyorPlate(MachineRecipe recipe) {
        super(recipe, new Modes("regular", "fast"), new Track(65, 108, 80));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        builder.addSlot(CRAFTING_STATION, 10, 95).addItemStacks(recipe.kept().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("belt.run")));
        builder.addSlot(CRAFTING_STATION, 35, 95).setSlotName(ProcessLayout.MODULE)
                .addItemStacks(recipe.kept().getLast().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("belt.drives")));
    }

    /// The warehouse starts full in the 3D study as well.
    @Override int loadPercent() { return latched() ? 0 : 100; }

    @Override Switch switchAt(double x, double y) {
        boolean gate = x >= 159 && x < 200 && y >= 23 && y < 84;
        boolean handle = x >= 151 && x < 200 && y >= 89 && y < 118;
        return gate || handle ? BELT_BACKUP : Switch.NONE;
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var line = BeltTrial.at(frame.phase(), latched());
        float time = frame.phase() * BeltTrial.STEPS;
        float slide = time - (int) time;
        var metrics = upgraded() ? FAST : NORMAL;
        ProcessArt.text(g, text("belt.section"), 60, 24, 34, SILVER);
        ProcessArt.text(g, text("belt.first"), 98, 24, 35, SILVER);
        ProcessArt.text(g, text("belt.capacity"), 140, 24, 41, SILVER);
        ProcessArt.text(g, metrics.segment, 60, 36, 34, PAPER);
        ProcessArt.text(g, latched() ? metrics.delayed : metrics.first, 98, 36, 35, latched() ? JAM : PAPER);
        ProcessArt.text(g, metrics.steady, 140, 36, 42, MINT);
        cassette(g, 20, line.source(), false);
        cassette(g, 184, line.delivered(), line.full());
        float push = (line.moving() & 1) == 0 ? 0 : Math.max(0, 1 - slide * 2);
        part(g, 12 + Math.round(9 * push), 61, 64, 16, 19, 6);
        int drive = frame.sprite(BeltTrial.STEPS, 8);
        for (int i = 0; i < BeltTrial.LENGTH; i++) {
            int x = 42 + 24 * i;
            int bit = 1 << i;
            boolean held = (line.waiting() & bit) != 0;
            boolean moving = (line.moving() & bit) != 0;
            part(g, x + 6, 52, held ? 88 : moving ? 76 : 64, 4, 12, 4);
            if (moving || held) part(g, x - 8 + (held ? 24 : Math.round(24 * slide)), 59, 0, 0, 16, 8);
            if (upgraded()) part(g, x + 6, 75, 64 + 13 * (drive % 4), 27 + 14 * (drive / 4), 13, 13);
        }
        Transmission.belt(g, 36, 67, 132, (int) (time * BeltTransfer.stepTicks(upgraded())), upgraded());
        int hot = highlighting(BELT_BACKUP) ? 32 : 0;
        part(g, 160, 52, hot + (line.full() ? 16 : 0), 16, 14, 14);
        part(g, latched() ? 182 : 155, 104, hot + (latched() ? 16 : 0), 32, 14, 10);
        ProcessArt.text(g, text(latched() ? "belt.test" : "belt.free"), 175, 93, 42, latched() ? JAM : MINT);
        ProcessArt.text(g, stage(frame.phase()), 104, 92, 82, line.waiting() != 0 && line.full() ? JAM : PAPER);
        for (int i = 0; i < BeltTrial.STEPS; i++) {
            int x = 65 + i * 80 / BeltTrial.STEPS;
            int ink = latched() && i < BeltTrial.RELEASE ? JAM : MINT;
            g.fill(x, i % 2 == 0 ? 105 : 107, x + 3, 111, i < time ? ink : 0xFF425660);
        }
    }

    private static void cassette(GuiGraphicsExtractor g, int center, int count, boolean full) {
        ProcessArt.text(g, full ? text("belt.full") : COUNTS[count], center, 28, 22, full ? JAM : PAPER);
        for (int i = 0; i < (full ? BeltTrial.INGOTS : count); i++)
            part(g, center - 9, 62 - 4 * i, full ? 36 : 16, 0, 18, 4);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, width, height, 128, 64);
    }

    @Override String step(double phase) {
        var line = BeltTrial.at(phase, latched());
        if (line.source() == BeltTrial.INGOTS) return "belt_pickup";
        if (line.delivered() == BeltTrial.INGOTS) return "belt_done";
        if (latched() && !line.full() && line.delivered() < BeltTrial.LENGTH) return "belt_resume";
        if (line.waiting() != 0) return "belt_queue";
        return line.delivered() == 0 ? "belt_move" : "belt_arrive";
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings rates) {
        var readings = fast ? FAST : NORMAL;
        tip.add(text(fast ? "belt.drives" : "belt.run"));
        tip.add(text("belt.interval", readings.interval, readings.steady));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var metrics = upgraded() ? FAST : NORMAL;
        if (switchAt(x, y) == BELT_BACKUP) {
            tip.add(text(latched() ? "belt.disable" : "belt.enable", metrics.release));
            tip.add(text("belt.space", metrics.release, metrics.delayed));
        } else if (x < 40 && y < 85) tip.add(text("belt.stock"));
        else if (x < 117 && y < 48) {
            tip.add(text("belt.first_formula", metrics.segment, metrics.first));
            if (latched()) tip.add(text("belt.space", metrics.release, metrics.delayed));
        } else if (x >= 40 && y < 85) tip.add(text("belt.interval", metrics.interval, metrics.steady));
        else if (x >= 60 && x < 150 && y < 118) tip.add(text("plate.seek"));
    }
}
