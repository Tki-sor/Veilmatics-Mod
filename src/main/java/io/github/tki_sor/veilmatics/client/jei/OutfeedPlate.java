package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.OutfeedTrial.COPPER;
import static io.github.tki_sor.veilmatics.simulation.OutfeedTrial.CYAN;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.OutfeedTrial;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// Let the operator close either receiver, inspect a paid pair and reopen
/// a lane without repeating a single receipt. This is a logistics cutaway,
/// not a recipe that duplicates the trays or modifies the connected block.
final class OutfeedPlate extends ProcessPlate {
    private static final String[] PARTS = {"die", "split", "tray", "crate"};
    private static final int SPEED = 0, RELOAD = 3;
    private static final Component NORMAL = Component.literal("1×"), SLOW = Component.literal("¼×");
    private static final OutfeedTrial FIRST = new OutfeedTrial(COPPER, false);

    private static Component label(String path, Object... data) {
        return MachineRecipe.text("outfeed." + path, data);
    }

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "outfeed", "outfeed.title", List.of(),
                List.of(stack(Port.LEFT, JIG_TABLE_ITEM.get(), 1), stack(Port.FRONT, TWIN_OUTFEED_ITEM.get(), 1),
                        stack(Port.REAR, TRANSFER_TRAY_ITEM.get(), 2), stack(Port.RIGHT, WORKS_CRATE_ITEM.get(), 2)),
                List.of(), ProcessStats.unpowered(OutfeedTrial.STROKE), label("lesson"), label("scope"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int k = 0; k < PARTS.length; k++)
            builder.addSlot(CRAFTING_STATION, 4 + k * 20, 99).addItemStacks(recipe.kept().get(k).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label("part." + PARTS[k])));
    }

    OutfeedPlate(MachineRecipe recipe) {
        super(recipe, new Modes(label("free"), label("sync")), new Track(116, 111, 80));
        preview().singlePass();
        seed(false);
    }

    void seed(boolean sync) { run(sync ? new OutfeedTrial(COPPER, true) : FIRST, 0, true, now()); }

    OutfeedTrial trial() { return preview().outfeed == null ? FIRST : preview().outfeed; }
    private boolean slow() { return preview().setting(SPEED, 1) != 0; }
    private static String clock(double ticks) { return EngineeringUnits.duration(ticks / Electrical.TICKS_PER_SECOND); }

    private void run(OutfeedTrial trial, double phase, boolean playing, long time) {
        var p = preview();
        p.outfeed = trial;
        p.select(trial.coupled(), time);
        p.cycleTicks(trial.ticks() * (slow() ? 4 : 1), time);
        p.seek(phase, time);
        if (playing) p.togglePause(time);
    }

    @Override int keyAt(double x, double y) {
        if (x >= 147 && x < 201) {
            if (y >= 20 && y < 51) return CYAN;
            if (y >= 61 && y < 91) return COPPER;
        }
        if (x >= 5 && x < 47 && y >= 25 && y < 87) return RELOAD;
        if (x >= 84 && x < 112 && y >= 97 && y < 118) return SPEED;
        return -1;
    }

    @Override void selectUpgrade(boolean advanced) {
        if (advanced != trial().coupled()) redirect(trial().full(), advanced);
    }

    private void redirect(int mask, boolean sync) {
        long t = now();
        float phase = preview().frame(t).phase();
        var next = trial().change(phase, mask, sync);
        run(next.trial(), next.phase(), phase >= 1 || !preview().paused(), t);
    }

    @Override void pressKey(int key) {
        switch (key) {
            case CYAN, COPPER -> redirect(trial().full() ^ key, trial().coupled());
            case RELOAD -> run(new OutfeedTrial(trial().full(), trial().coupled()), 0, true, now());
            case SPEED -> {
                var p = preview();
                long time = now();
                p.settingAt(SPEED, slow() ? 0 : 1);
                p.cycleTicks(trial().ticks() * (slow() ? 4 : 1), time);
            }
        }
    }

    @Override Component stage(double phase) {
        var load = trial().frame(phase).load();
        return label(load.empty() ? "done" : load.held() ? "held" : load.crossing() ? "cross" : "open");
    }

    @Override Component inspectionLabel(double phase) { return Component.literal(clock(phase * trial().ticks())); }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var at = trial().frame(phase).load();
        tip.add(label("count", at.cyan(), at.copper(), Integer.bitCount(at.wings())));
        if (at.held()) tip.add(label("retry", clock(OutfeedTrial.RETRY)));
        else if (at.crossing()) tip.add(label("crossing", clock(OutfeedTrial.STROKE)));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean sync, Ratings ignored) {
        tip.add(label(sync ? "sync.help" : "free.help"));
        tip.add(label("clutch"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        switch (key) {
            case CYAN, COPPER -> {
                tip.add(label(key == CYAN ? "cyan" : "copper"));
                tip.add(label((trial().full() & key) != 0 ? "clear" : "fill"));
            }
            case RELOAD -> tip.add(label("reload"));
            case SPEED -> tip.add(label(slow() ? "realtime" : "slow"));
            default -> {
                if (y >= 94 && x < 83) return;
                tip.add(label("travel", clock(OutfeedTrial.STROKE)));
                tip.add(label(trial().coupled() ? "sync.help" : "free.help"));
            }
        }
        describePosition(tip, preview().frame(now()).phase());
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var trial = trial();
        var sample = trial.frame(frame.phase());
        OutfeedCutaway.draw(g, sample, trial.full(), overKey(CYAN), overKey(COPPER), overKey(RELOAD));
        for (int side = CYAN; side <= COPPER; side++) {
            boolean full = (trial.full() & side) != 0;
            int y = side == CYAN ? 35 : 76;
            text(g, label(full ? "full" : "ready"), 178, y + 3, 34, full ? RED : side == CYAN ? MINT : GOLD);
        }
        text(g, slow() ? SLOW : NORMAL, 98, 103, 20, overKey(SPEED) ? GOLD : PAPER);
        text(g, label("arrived", sample.load().cyan() + sample.load().copper()), 156, 97, 82, SILVER);
        if (trial.first() != trial.ticks()) {
            int split = 116 + Math.round(80F * trial.first() / trial.ticks());
            g.fill(split, 106, split + 1, 116, GOLD);
        }
        int cursor = 116 + Math.round(80 * frame.phase());
        if (cursor > 116) g.fill(116, 110, cursor, 112, MINT);
        g.fill(cursor - 1, 107, cursor + 2, 115, PAPER);
    }
}
