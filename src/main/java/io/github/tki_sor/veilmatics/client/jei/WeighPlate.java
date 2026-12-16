package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.WeighLot;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// A closed inventory experiment. A full order stays on the pan all the way
/// through JEI history. Only clicking the receiving pan advances to a new lot.
final class WeighPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("weigh_parts");
    private static final int TAKE = 0, REFILL = 1, DOWN = 2, UP = 3;
    private static final int START = 18;
    private static final int PUNCH = 10, RACK_X = 89, RACK_WIDTH = 64;
    private int readingTick = -1;
    private Component time = Component.empty();
    private static final String[] FIT = {"bin", "line", "stop", "signal"};
    private static final Component[] DIGITS = new Component[WeighLot.STACK + 1];

    static {
        for (int i = 0; i < DIGITS.length; i++) DIGITS[i] = Component.literal(Integer.toString(i));
    }

    private WeighLot trial = WeighLot.FIRST;
    private long warned;
    private int lastPan = -1, stop = -1;
    private Component receipt = Component.empty();
    private Component mark = Component.empty();

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "check_rail", "pan.title", List.of(),
                List.of(stack(Port.LEFT, WORKS_CRATE_ITEM.get(), 1), stack(Port.TOP, BELT_ITEM.get(), 1),
                        stack(Port.RIGHT, WEIGH_PAN_ITEM.get(), 1), stack(Port.REAR, Items.COMPARATOR, 1)),
                List.of(), ProcessStats.unpowered(WeighLot.FIRST.ticks(false)),
                text("pan.how"), text("pan.scope"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++)
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 99).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("pan.part." + FIT[i])));
    }

    WeighPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("pan.basic"), text("pan.quick")), new Track(89, 111, 107),
                WeighLot.FIRST.ticks(true));
        preview().singlePass();
    }

    /// History may restore a different preview on the same layout.
    private WeighLot order() {
        var tape = preview();
        int ceiling = tape.setting(0, WeighLot.EXAMPLE);
        int taken = tape.setting(1, 0);
        int elapsed = tape.setting(2, 0);
        if (trial.stop() != ceiling || trial.removed() != taken || trial.start() != elapsed)
            trial = new WeighLot(ceiling, taken, elapsed);
        return trial;
    }

    private void run(WeighLot batch, double fraction, boolean roll) {
        var tape = preview();
        long time = now();
        tape.settingAt(0, batch.stop());
        tape.settingAt(1, batch.removed());
        tape.settingAt(2, batch.start());
        tape.cycleTicks(batch.ticks(upgraded()), time);
        tape.seek(batch.spent() ? 1 : fraction, time);
        if (roll && !batch.spent() && fraction < 1) tape.togglePause(time);
    }

    void preset(int quantity) {
        run(new WeighLot(Math.clamp(quantity, 1, WeighLot.STACK), 0, 0), 0, true);
    }

    @Override void selectUpgrade(boolean fast) {
        super.selectUpgrade(fast);
        preview().cycleTicks(order().ticks(fast), now());
    }

    private void set(int units) {
        var batch = order();
        if (units == batch.stop()) return;
        var stock = batch.at(preview().frame(now()).phase());
        var adjusted = batch.adjust(stock, units);
        if (adjusted == batch) {
            warned = now() + 900;
            return;
        }
        warned = 0;
        run(adjusted, adjusted.preserve(stock), !preview().paused() || stock.blocked());
    }

    // The rack and clock sit above the continuous scrubber. Each tooth
    // addresses a real arrival, not a uniformly spaced animation sample.
    @Override int keyAt(double x, double y) {
        if (y >= 96 && y < 106 && x >= RACK_X && x < RACK_X + RACK_WIDTH) {
            int n = order().contacts();
            if (n > 0) return PUNCH + (int)(x - RACK_X) * n / RACK_WIDTH;
        }
        if (y >= 21 && y < 71) {
            if (x < 40) return REFILL;
            if (x >= 88 && x < 153) return TAKE;
        }
        if (y >= 72 && y < 95) {
            if (x < 15) return DOWN;
            if (x >= 148 && x < 160) return UP;
        }
        return -1;
    }

    @Override void pressKey(int code) {
        var batch = order();
        if (code >= PUNCH) {
            int i = code - PUNCH + 1;
            if (i <= batch.contacts()) preview().seek(batch.contact(i), now());
            return;
        }
        switch (code) {
            case REFILL -> preset(batch.stop());
            case DOWN -> set(Math.max(1, batch.stop() - 1));
            case UP -> set(Math.min(WeighLot.STACK, batch.stop() + 1));
            case TAKE -> {
                var stock = batch.at(preview().frame(now()).phase());
                if (stock.pan() != 0) {
                    warned = 0;
                    run(batch.take(stock), 0, true);
                }
            }
        }
    }

    @Override boolean regulator(double x, double y) {
        return y >= 72 && y < 95 && x >= 15 && x < 148;
    }
    @Override void beginAdjust(double x, double y) { adjust(x, y); }
    @Override void adjust(double x, double y) {
        set(Math.clamp((int)Math.round((x - START) / 2) + 1, 1, WeighLot.STACK));
    }

    @Override Component stage(double phase) {
        var stock = order().at(phase);
        return text(stock.empty() ? "pan.empty" : stock.full() ? "pan.full" :
                stock.belt() == 0 ? "pan.fetch" : "pan.travel");
    }

    @Override Component inspectionLabel(double phase) {
        var stock = order().at(phase);
        return Component.literal(stock.pan() + "/" + stock.stop());
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var r = order().at(phase);
        tip.add(text("pan.check", r.crate(), r.belt(), r.pan(), r.removed()));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings rates) {
        tip.add(text("pan.rhythm", EngineeringUnits.duration(Electrical.seconds(2 * BeltTransfer.stepTicks(fast))),
                BeltTransfer.itemsPerMinute(fast)));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var batch = order();
        int key = keyAt(x, y);
        if (key >= PUNCH) {
            int i = key - PUNCH + 1;
            double phase = batch.contact(i);
            tip.add(text(i > batch.quota() ? "pan.waiting" : "pan.contact", i, preview().clockAt(phase)));
            describePosition(tip, phase);
            return;
        }
        var stock = batch.at(preview().frame(now()).phase());
        if (y >= 72 && y < 95) {
            tip.add(text("pan.set", stock.stop()));
            tip.add(text("pan.control"));
            if (stock.pan() > 0) tip.add(text("pan.floor", stock.pan()));
        } else if (keyAt(x, y) == REFILL) {
            tip.add(text("pan.renew"));
            tip.add(text("pan.check", stock.crate(), stock.belt(), stock.pan(), stock.removed()));
        } else if (keyAt(x, y) == TAKE) {
            tip.add(text("pan.read", stock.pan(), stock.stop()));
            tip.add(text(stock.blocked() ? "pan.blocked" : "pan.take"));
            tip.add(text("pan.hand"));
        } else if (x >= 153 && y < 71) {
            tip.add(text("pan.voltage", stock.signal()));
            tip.add(text("pan.part.signal"));
        } else if (y < 71) {
            tip.add(text(stock.blocked() ? "pan.blocked" : "pan.single"));
            describeMode(tip, upgraded(), rates());
        } else tip.add(text("pan.check", stock.crate(), stock.belt(), stock.pan(), stock.removed()));
    }

    private static void sprite(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 96, 48);
    }

    private void register(GuiGraphicsExtractor g, WeighLot batch, WeighLot.Reading stock) {
        int total = batch.contacts();
        if (total == 0) {
            ProcessArt.text(g, text("pan.renew"), 142, 98, 105, PAPER);
            return;
        }
        int punched = stock.pan() + (stock.blocked() ? 1 : 0);
        int tick = upgraded() ? Math.ceilDiv(stock.elapsed(), 2) : stock.elapsed();
        if (readingTick != tick) {
            readingTick = tick;
            time = Component.literal(EngineeringUnits.duration(Electrical.seconds(tick)));
        }
        ProcessArt.text(g, time, 176, 98, 43, PAPER);
        for (int i = 0; i < total; i++) {
            int left = RACK_X + Math.ceilDiv(i * RACK_WIDTH, total);
            int end = RACK_X + Math.ceilDiv((i + 1) * RACK_WIDTH, total);
            int width = end - left;
            boolean waiting = i == batch.quota();
            boolean over = overKey(PUNCH + i);
            int color = over ? PAPER : i < punched ? (waiting ? RED : MINT) : waiting ? GOLD : 0xff49646c;
            int roof = over || waiting ? 97 : i % 8 == 7 ? 98 : (i & 1) == 0 ? 100 : 101;
            g.fill(left, roof, end - (width >= 3 ? 1 : 0), 105, color);
            if (width >= 5) {
                int hole = (left + end - 1) / 2;
                g.fill(hole - 1, roof + 1, hole + 1, 104, INK);
            }
            if (waiting) g.fill(left, 98, end, 100, INK);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var batch = order();
        var stock = batch.at(frame.phase());
        if (stock.stop() != stop) {
            stop = stock.stop();
            mark = text("pan.mark", stop);
        }
        if (stock.pan() != lastPan) {
            lastPan = stock.pan();
            receipt = text("pan.pick", lastPan);
        }
        int loaded = stock.full() ? RED : stock.pan() == 0 ? SILVER : MINT;
        boolean reject = warned > now();
        if (overKey(REFILL) || batch.spent()) g.fill(5, 22, 39, 69, 0x35FDB770);
        ProcessArt.text(g, DIGITS[stock.crate()], 22, 40, 21, stock.crate() > 0 ? PAPER : SILVER);
        ProcessArt.text(g, text("pan.out", stock.removed()), 65, 25, 42, GOLD);
        int elapsed = upgraded() ? stock.elapsed() / 2 : stock.elapsed();
        Transmission.belt(g, 38, 49, 53, elapsed, upgraded());
        if (stock.belt() != 0) {
            int left = 36 + Math.round(stock.progress() * 43);
            sprite(g, left, 43, 0, 15, 13, 6);
        }
        if (stock.blocked()) {
            g.fill(89, 41, 92, 52, INK);
            g.fill(90, 41, 91, 50, RED);
            g.fill(88, 40, 93, 42, RED);
        }
        // The load squashes two springs. Individual plates give way to a
        // compact pile for big lots; the actual count stays on the lever.
        int depression = Math.round(5 * stock.pan() / (float) stop);
        int deck = 44 + depression;
        for (int i = 0; i < 2; i++) {
            int u = 100 + 28 * i;
            for (int v = deck + 5; v < 57; v++) {
                int offset = (v - deck) % 3;
                g.fill(u + offset, v, u + 7 + offset, v + 1, offset == 1 ? 0xffcca373 : 0xff725748);
            }
        }
        sprite(g, 92, deck, 0, 0, 52, 7);
        int layers = Math.min(7, stock.pan());
        for (int i = 1; i <= layers; i++) sprite(g, 103, deck - i * 3, 0, 8, 28, 4);
        if (stock.full()) sprite(g, 136, 22, 55, 0, 14, 24);
        else sprite(g, 137, 33, 71, 0, 10, 12);
        if (overKey(TAKE) && stock.pan() > 0) g.fill(93, 55, 146, 69, 0x3CFEB55E);
        ProcessArt.text(g, receipt, 119, 58, 51, overKey(TAKE) ? GOLD : loaded);

        int signal = stock.signal();
        // Fifteen indexed contacts, plus the dead spot. A clear ceramic scale
        // and a physical warning pennant make red/green discrimination optional.
        double theta = Math.PI * (.12 + .76 * signal / 15.0);
        for (int i = 2; i <= 16; i++) {
            int u = 178 - (int)Math.round(Math.cos(theta) * i);
            int v = 47 - (int)Math.round(Math.sin(theta) * i);
            g.fill(u, v, u + 2, v + 2, INK);
            g.fill(u, v, u + 1, v + 1, signal == 15 ? RED : PAPER);
        }
        sprite(g, 175, 44, 48, 10, 7, 7);
        for (int i = 0; i < signal; i++)
            g.fill(157 + i * 3, 65, 159 + i * 3, 68, i == 14 ? RED : MINT);
        ProcessArt.text(g, DIGITS[signal], 181, 54, 22, signal == 15 ? RED : PAPER);

        int pointer = START + 2 * (stop - 1);
        if (stock.pan() > 0) g.fill(START - 1, 89, START - 1 + stock.pan() * 2, 91, reject ? RED : 0xff4f998e);
        if (adjusting()) g.fill(START, 82, pointer + 1, 83, GOLD);
        sprite(g, pointer - 5, 73, 30, 8, 11, 16);
        if (reject) g.fill(pointer - 2, 75, pointer + 3, 79, RED);
        if (overKey(UP)) g.fill(148, 76, 159, 91, 0x44FFCF90);
        if (overKey(DOWN)) g.fill(3, 76, 14, 91, 0x44FFCF90);
        ProcessArt.text(g, mark, 180, 79, 36, reject ? RED : GOLD);

        int tick = 89 + Math.round(107 * frame.phase());
        register(g, batch, stock);
        g.fill(89, 110, tick, 113, loaded);
        sprite(g, tick - 2, 108, 43, 8, 5, 8);
    }
}
