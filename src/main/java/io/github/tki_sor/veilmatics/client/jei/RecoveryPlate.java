package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.*;
import static io.github.tki_sor.veilmatics.simulation.RecoveryTrial.*;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.RecoveryTrial;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// Eight scheduled boiler loads. The lower detent is the instant the furnace
/// receives stock, not a reset button and not a shortcut to free heat.
final class RecoveryPlate extends ProcessPlate {
    private static final Identifier PARTS = ProcessArt.texture("recovery_parts");
    private static final List<ServiceTag> LINKS = List.of(Route.JACKET.at(62, 44), Route.WARM_STOCK.at(132, 24, text("recover.press")));
    private static final int JACKET = 6, BANK = 7, RECEIVER = 8, RESET = 9;
    private static final Component[] STORED = IntStream.rangeClosed(0, BANK_SIZE)
            .mapToObj(n -> Component.literal(EngineeringUnits.energy(n * HEAT_PER_BATCH_J))).toArray(Component[]::new);
    private static final Component[] GOODS = IntStream.rangeClosed(0, SLOTS)
            .mapToObj(n -> text("recover.goods", n)).toArray(Component[]::new);
    private static final Component[] MARKS = IntStream.rangeClosed(0, SLOTS)
            .mapToObj(n -> n == SLOTS ? text("recover.no_stock") : time(n * PERIOD)).toArray(Component[]::new);
    private static final Component HOLD = text("recover.blocked");
    private RecoveryTrial tape;
    private int lastHeat = -1;
    private Component heat;

    RecoveryPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("recover.pass"), text("recover.hold")), new Track(10, 103, 184));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var kept = recipe.kept();
        retained(builder, kept.get(0), 6, 23, text("recover.loads"));
        retained(builder, kept.get(1), 27, 23, text("steam.return"));
        retained(builder, kept.get(2), 48, 23, text("recover.reserve"));
        retained(builder, kept.get(3), 79, 23, text("recover.core"));
        retained(builder, kept.get(4), 149, 23, text("recover.side"));
    }

    private static Component time(int tick) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(tick)));
    }
    int faceMask() { return preview().setting(0, 0); }
    int startSlot() { return preview().setting(1, 0); }
    void showCooling(int openFaces) {
        preview().settingAt(0, (1 << Math.clamp(openFaces, 0, AREAS)) - 1);
    }
    private RecoveryTrial run() {
        int open = Integer.bitCount(faceMask());
        if (tape == null || tape.vents() != open || tape.delay() != startSlot() || tape.locked() != upgraded())
            tape = new RecoveryTrial(startSlot(), open, upgraded());
        return tape;
    }

    @Override List<ServiceTag> tags() { return LINKS; }
    @Override boolean regulator(double x, double y) {
        return y >= 110 && x >= 2 && x < 203;
    }
    @Override void adjust(double x, double y) {
        preview().settingAt(1, Math.clamp((int) Math.round((x - 10) / 23), 0, SLOTS));
    }
    @Override int keyAt(double x, double y) {
        if (y >= 42 && y < 54 && x >= 11 && x < 51) return (int) (x - 11) / 10;
        if (y < 42 || y >= 97) return y >= 21 && y < 41 && x >= 99 && x < 129 ? RESET : -1;
        if (x < 61) return JACKET;
        return x < 144 ? BANK : RECEIVER;
    }

    @Override void pressKey(int key) {
        if (key >= 0 && key < AREAS) {
            preview().settingAt(0, faceMask() ^ 1 << key);
        } else if (key == RESET) {
            showCooling(0);
            preview().settingAt(1, 0);
            selectUpgrade(false);
            preview().seek(0, now());
            preview().togglePause(now());
        } else if (key == RECEIVER) {
            preview().settingAt(1, startSlot() == SLOTS ? 0 : SLOTS);
        } else if (key == JACKET) {
            showCooling(faceMask() == 0 ? AREAS : 0);
        } else if (key == BANK) {
            var trial = run();
            int from = trial.at(preview().frame(now()).phase()).tick();
            for (int n = 1; n <= END; n++) {
                int t = (from + n) % (END + 1);
                Trace at = trial.tick(t);
                if (t == 0 || at.pickedAt() == t || at.spentAt() == t || t == END) {
                    preview().seek(phase(t), now());
                    return;
                }
            }
        }
    }

    @Override Component stage(double phase) {
        var q = run().at(phase);
        if (q.tick() == END) return GOODS[q.steel()];
        if (q.stroke() > 0) return text("recover.forging");
        if (!q.fired(q.slot())) return HOLD;
        return text("recover.count", q.hot());
    }
    @Override Component inspectionLabel(double phase) { return time(run().at(phase).tick()); }

    private void cut(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, width, height, 128, 64);
    }
    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var trial = run();
        var q = trial.at(frame.phase());
        int intake = q.tick() - q.pickedAt(), release = q.tick() - q.spentAt();
        // The red mark belongs to the tank, not to the retained water level.
        for (int i = 0; i < AREAS; i++) {
            boolean open = (faceMask() & 1 << i) != 0;
            cut(g, 12 + 10 * i, 43, 38 + (open ? 10 : 0) + (overKey(i) ? 20 : 0), 0, 8, 10);
            if (open && q.jacketJ() != 0) {
                int y = 56 + (q.tick() / 3 + i * 3) % 9;
                g.fill(14 + 10 * i, y, 17 + 10 * i, y + 1, MINT);
            }
        }
        int gauge = Math.ceilDiv(q.jacketJ() * 36, HEAT_PER_BATCH_J);
        if (gauge > 0) g.fill(12, 70, 12 + gauge, 73, gauge == 36 ? RED : GOLD);
        if (lastHeat != q.jacketJ()) {
            lastHeat = q.jacketJ();
            heat = Component.literal(EngineeringUnits.energy(lastHeat));
        }
        ProcessArt.text(g, heat, 31, 85, 52, overKey(JACKET) ? GOLD : WATER);
        cut(g, 105, 26, upgraded() ? 94 : 80, 0, 13, 10);
        if (overKey(RESET)) g.fill(104, 37, 119, 38, GOLD);
        for (int i = 0; i < BANK_SIZE; i++) {
            boolean flash = i + 1 == q.hot() && intake < REARM_TICKS;
            cut(g, 76 + i * 13, 51, i < q.hot() ? flash ? 24 : 12 : 0, 0, 11, 21);
        }
        if (intake < 8) {
            int x = 54 + 2 * intake;
            g.fill(x, 63, x + 4, 66, GOLD);
        }
        if (release < 8) {
            int x = 131 + 2 * release;
            g.fill(x, 63, x + 4, 66, GOLD);
        }
        ProcessArt.text(g, STORED[q.hot()], 101, 85, 60, overKey(BANK) || q.hot() > 0 ? GOLD : SILVER);
        if (q.stroke() > 0) {
            cut(g, 154, 52, q.stroke() < 4 ? 2 : 44, 38, 38, 14);
            int anneal = q.stroke() <= 2 ? 1 : q.stroke() <= 5 ? 2 : 3;
            cut(g, 153 + q.stroke() * 3, 61, 2 + 22 * anneal, 28, 20, 6);
        } else if (q.tick() >= startSlot() * PERIOD && startSlot() < SLOTS) {
            cut(g, 144, 61, 2, 28, 20, 6);
        }
        ProcessArt.text(g, GOODS[q.steel()], 173, 85, 52, overKey(RECEIVER) ? GOLD : PAPER);
        ProcessArt.text(g, MARKS[startSlot()], 184, 27, 35, adjusting() ? GOLD : SILVER);
        for (int i = 0; i < SLOTS; i++) {
            int mark = q.tick() < i * PERIOD ? 0 : q.fired(i) ? 1 : 2;
            cut(g, 10 + 23 * i, 99, 23 * mark, 54, 21, 9);
        }
        int position = 10 + q.tick() * 184 / END;
        cut(g, position - 2, 97, 89, 50, 5, 12);
        cut(g, 2 + startSlot() * 23, 109, startSlot() == SLOTS ? 57 : 38, 9, 17, 13);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean locked, Ratings ignored) {
        tip.add(text(locked ? "recover.isolated" : "recover.core"));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var trial = run();
        var q = trial.at(preview().frame(now()).phase());
        var result = trial.at(1);
        if (adjusting() || regulator(x, y)) {
            tip.add(text("recover.schedule", MARKS[startSlot()]));
            tip.add(text("recover.drag"));
        } else switch (keyAt(x, y)) {
            case JACKET -> {
                tip.add(text("recover.cool", heatAt(q.jacketJ()), heatAt(q.lostJ())));
                tip.add(text("recover.all"));
            }
            case BANK -> {
                tip.add(text("recover.stored", q.hot(), STORED[q.hot()]));
                tip.add(text("recover.step"));
                tip.add(text("recover.reclaim"));
            }
            case RECEIVER -> {
                tip.add(text("recover.billet", result.inUse(), result.steel()));
                tip.add(text("recover.feed"));
            }
            case RESET -> tip.add(text("recover.reset"));
            default -> {
                int key = keyAt(x, y);
                if (key < 0 || key >= AREAS) return;
                tip.add(text("recover.faces", trial.vents(), EngineeringUnits.power(trial.vents() * FACE_W)));
                tip.add(text("recover.set"));
            }
        }
        tip.add(text("recover.result", Integer.bitCount(result.fires()), heatAt(result.powerJ()), result.steel()));
    }
    private static String heatAt(int joules) { return EngineeringUnits.energy(joules); }
}
