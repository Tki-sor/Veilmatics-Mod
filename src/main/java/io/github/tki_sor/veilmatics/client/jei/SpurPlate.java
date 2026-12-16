package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.SpurTrial.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.server.ValleyReading;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SpurRatchet;
import io.github.tki_sor.veilmatics.simulation.SpurTrial;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// One accepted item = one tooth, one ticket punch. The belt keeps the item
/// on a refusal; the branch can be reconnected without restarting the order.
final class SpurPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("spur_parts");
    private static final int NEW = 9, PROFILE = 10, MARK = 20;
    private static final String[] PART = {"mount", "belt", "crate", "signal"};
    private static final Component[] CAMS = {Component.literal("1:1"), Component.literal("2:1"),
            Component.literal("4:1"), Component.literal("A+"), Component.literal("2+2")};
    private static final Component[] COUNT = IntStream.rangeClosed(0, LOT).mapToObj(Integer::toString)
            .map(Component::literal).toArray(Component[]::new);
    private static final Component A = Component.literal("A"), B = Component.literal("B");
    private static final String STATUS = "status.veilmatics.spur_arm.";

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "belt_spur", "divert.title", List.of(),
                List.of(stack(Port.TOP, SPUR_ARM_ITEM.get(), 1), stack(Port.BOTTOM, BELT_ITEM.get(), 1),
                        stack(Port.LEFT, WORKS_CRATE_ITEM.get(), 1), stack(Port.REAR, Items.LEVER, 1)),
                List.of(), ProcessStats.unpowered(TWIN.ticks(false)), text("divert.intro"),
                Component.translatable("tooltip.veilmatics.item.spur_arm.mount"), text("divert.actions"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < PART.length; i++)
            builder.addSlot(CRAFTING_STATION, 4 + 20 * i, 100).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("divert.part." + PART[i])));
    }

    SpurPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("pan.basic"), text("pan.quick")), new Track(89, 112, 107), TWIN.ticks(true));
        preview().singlePass();
    }

    private SpurTrial order() {
        var tape = preview().diverter;
        return tape == null ? TWIN : tape;
    }

    private void start(SpurTrial run, double from, boolean roll) {
        var tape = preview();
        long now = now();
        tape.diverter = run;
        tape.cycleTicks(run.ticks(upgraded()), now);
        tape.seek(from / run.steps(), now);
        if (roll && from < run.steps()) tape.togglePause(now);
    }

    /// Bring the local gear and the NEXT tooth from the K survey. Only a
    /// missing first side belt means bypass. A remote gap is not a rejection.
    void preset(ValleyReading.Approach feed) {
        if (!feed.fork()) return;
        var path = feed.path();
        int flags = path == ValleyReading.Path.BACKWARDS || (feed.gaps() & 1) != 0 ? UNPLUGGED : 0;
        if (feed.state() == ValleyReading.State.STOPPED) flags |= BYPASS;
        if (feed.state() == ValleyReading.State.FULL) flags |= SIDE_CLOSED;
        start(new SpurTrial(feed.cam(), feed.tooth(), flags), 0, true);
    }

    @Override void selectUpgrade(boolean fast) {
        super.selectUpgrade(fast);
        preview().cycleTicks(order().ticks(fast), now());
    }

    @Override int keyAt(double x, double y) {
        if (y >= 78 && y < 95 && x >= 3 && x < 201) {
            int cell = (int)x - 3;
            return cell % 40 < 38 ? PROFILE + cell / 40 : -1;
        }
        if (y >= 97 && y < 106 && x >= 89 && x < 197) {
            int n = ((int)x - 89) / 9;
            return n < order().contacts() ? MARK + n : -1;
        }
        if (x < 36 && y >= 21 && y < 50) return NEW;
        if (x >= 147 && x < 202 && y >= 20 && y < 45) return FRONT_CLOSED;
        if (x >= 147 && x < 202 && y >= 49 && y < 75) return SIDE_CLOSED;
        if (x >= 4 && x < 33 && y >= 52 && y < 74) return BYPASS;
        if (x >= 36 && x < 65 && y >= 52 && y < 74) return UNPLUGGED;
        return -1;
    }

    @Override void pressKey(int key) {
        SpurTrial run = order();
        var tape = preview();
        if (key >= MARK) {
            int i = key - MARK;
            if (i < run.contacts()) tape.seek(run.contact(i), now());
            return;
        }
        double phase = tape.frame(now()).phase();
        var s = run.at(phase);
        if (key >= PROFILE || key == NEW) {
            int cam = key == NEW ? run.cam() : key - PROFILE;
            start(new SpurTrial(cam, 0, s.next().flags()), 0, true);
            return;
        }
        var changed = run.flip(phase, key);
        boolean reset = s.routed() == LOT;
        start(changed, reset ? 0 : s.elapsed(), reset || s.waiting() || !tape.paused());
    }

    @Override Component stage(double phase) {
        var s = order().at(phase);
        if (s.waiting()) return text("divert.stall");
        if (s.finished()) return text("divert.done");
        if (s.moving() == Lane.SIDE) return text("divert.side");
        if (s.moving() == Lane.FRONT) return text("divert.front");
        return text("divert.under");
    }

    @Override Component inspectionLabel(double phase) {
        return Component.literal(order().at(phase).routed() + "/" + LOT);
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var s = order().at(phase);
        int belts = LOT - s.source() - s.front() - s.side();
        tip.add(text("divert.ledger", s.source(), belts, s.front(), s.side()));
        if (s.finished()) tip.add(text("divert.result", s.front()/2, s.side()/2));
        else if (s.waiting()) tip.add(text("divert.hold"));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings rates) {
        var step = EngineeringUnits.duration(Electrical.seconds(BeltTransfer.stepTicks(fast)));
        var duration = EngineeringUnits.duration(Electrical.seconds(TWIN.ticks(fast)));
        tip.add(text("divert.cycle", step, duration));
        tip.add(text("divert.basis"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        SpurTrial run = order();
        double phase = preview().frame(now()).phase();
        var s = run.at(phase);
        int key = keyAt(x, y);
        if (key >= MARK) {
            int i = key - MARK;
            var turn = run.turn(i);
            tip.add(text("divert.notch", i + 1, preview().clockAt(run.contact(i))));
            tip.add(text(turn.lane() == Lane.WAIT ? "divert.hold" : turn.overflow() ? "divert.spill" :
                    turn.lane() == Lane.SIDE ? "divert.side" : "divert.front"));
            describePosition(tip, run.contact(i));
            return;
        }
        if (key >= PROFILE) {
            int cam = key - PROFILE;
            tip.add(Component.translatable(STATUS + "cam" + cam));
            tip.add(text(cam == SpurRatchet.PAIRS ? "divert.pair" : "divert.spill"));
            tip.add(text("divert.choose"));
            return;
        }
        switch (key) {
            case NEW -> tip.add(text("divert.reset"));
            case FRONT_CLOSED, SIDE_CLOSED -> {
                tip.add(text(s.next().has(key) ? "divert.release" : "divert.catch", key == FRONT_CLOSED ? A : B));
                tip.add(text("divert.accept"));
            }
            case BYPASS -> {
                tip.add(text(s.next().has(key) ? "divert.break" : "divert.send"));
                tip.add(Component.translatable(STATUS + "locked"));
            }
            case UNPLUGGED -> {
                tip.add(text(s.next().has(key) ? "divert.connect" : "divert.pull"));
                tip.add(Component.translatable(STATUS + "absent"));
            }
            default -> {
                tip.add(Component.translatable(STATUS + "cam" + run.cam()));
                if (!s.finished()) tip.add(Component.translatable(STATUS + (s.next().has(BYPASS) ? "locked" :
                        s.next().has(UNPLUGGED) ? "absent" : s.next().preferSide() ? "branch" : "through")));
                else tip.add(text("divert.reset"));
            }
        }
        describePosition(tip, phase);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }

    private void terminal(GuiGraphicsExtractor g, int y, int gate, int count, Turn next, boolean holding) {
        boolean shut = next.has(gate);
        boolean front = gate == FRONT_CLOSED;
        int color = shut ? RED : front ? GOLD : MINT;
        if (overKey(gate)) g.fill(154, y, 202, y + 25, 0x5571b6ba);
        if (shut) part(g, 148, y + 2, 106, 25, 9, 22);
        if (holding && shut) g.outline(147, y + 1, 11, 24, RED);
        ProcessArt.text(g, front ? A : B, 168, y + 7, 10, color);
        ProcessArt.text(g, COUNT[count], 186, y + 7, 14, PAPER);
        // Completed pairs are joined bars. A solitary piece remains a dot.
        for (int i = 0; i < count; i += 2) {
            int x = 161 + 5 * (i/2);
            g.fill(x, y + 21, x + (i + 1 < count ? 4 : 2), y + 23, color);
        }
    }

    private void keys(GuiGraphicsExtractor g, int cam, Turn turn) {
        for (int i = 0; i < CAMS.length; i++) {
            int x = 3 + 40 * i;
            boolean hot = overKey(PROFILE + i);
            boolean active = i == cam;
            int shade = active ? 0xff314c50 : hot ? 0xff253f49 : 0xff182831;
            g.fill(x + 1, 79, x + 37, 93, shade);
            if (active) g.fill(x + 1, 78, x + 37, 79, GOLD);
            ProcessArt.text(g, CAMS[i], x + 19, 80, 30, hot ? PAPER : active ? GOLD : SILVER);
            int length = SpurRatchet.limit(i) + 1;
            int start = x + 19 - 3 * length;
            for (int j = 0; j < length; j++) {
                boolean side = SpurRatchet.sideDue(i, j);
                int from = start + 6 * j;
                g.fill(from, 90, from + 5, 92, side ? MINT : GOLD);
                if (active && j == turn.tooth()) g.fill(from + 1, 89, from + 4, 93, turn.inactive() ? RED : PAPER);
            }
        }
    }

    private void ticket(GuiGraphicsExtractor g, SpurTrial run, Reading sample, float phase) {
        for (int i = 0; i < LOT; i++) {
            int x = 89 + 9 * i;
            if (i >= run.contacts()) {
                g.fill(x + 1, 101, x + 6, 102, 0xff2c434c);
                continue;
            }
            Turn turn = run.turn(i);
            boolean side = turn.lane() == Lane.SIDE;
            boolean wait = turn.lane() == Lane.WAIT;
            int color = wait ? RED : side ? MINT : GOLD;
            boolean accepted = i < sample.routed();
            int row = side ? 102 : 99;
            if (wait) {
                g.fill(x + 2, 98, x + 5, 105, color);
                g.fill(x + 3, 102, x + 4, 103, INK);
            } else if (accepted) g.fill(x, row, x + 7, row + 3, color);
            else g.outline(x, row, 7, 3, side ? 0xff467670 : 0xff895d41);
            if (turn.inactive()) g.fill(x + 2, 103, x + 5, 104, RED);
            else if (turn.overflow()) g.fill(x + 3, 98, x + 4, 105, SILVER);
            if (overKey(MARK + i)) g.outline(x - 1, 97, 9, 9, PAPER);
        }
        int pointer = 89 + Math.round(107 * phase);
        g.fill(89, 111, pointer, 113, sample.waiting() ? RED : MINT);
        part(g, pointer - 3, 107, 17, 49, 7, 9);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        SpurTrial run = order();
        Reading s = run.at(frame.phase());
        Turn next = s.next();
        int tick = (int)(s.elapsed() * BeltTransfer.stepTicks(upgraded()));
        if (overKey(NEW)) g.fill(2, 22, 32, 50, 0x55ebae64);
        ProcessArt.text(g, COUNT[s.source()], 17, 31, 17, s.source() > 0 ? PAPER : SILVER);
        Transmission.belt(g, 35, 33, 117, tick, upgraded());
        boolean onSpur = s.moving() == Lane.SIDE;
        // The sample has only one fork. Removing the side connection does
        // not recall an item already accepted by the downstream belt.
        if (!next.has(UNPLUGGED) || onSpur) {
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(84, 40);
            pose.rotate((float)(Math.PI / 2));
            Transmission.belt(g, 0, 0, 25, tick, upgraded());
            pose.popMatrix();
            Transmission.belt(g, 79, 61, 73, tick, upgraded());
        } else {
            g.fill(77, 48, 83, 50, RED);
            g.fill(77, 56, 83, 58, RED);
        }
        boolean target = !next.inactive() && (next.lane() == Lane.SIDE
                || next.lane() == Lane.WAIT && next.preferSide());
        double progress = s.progress();
        double swing = onSpur ? Math.max(0, 1 - progress * 2.8)
                : s.approaching() && target ? Math.clamp((progress - .63) * 3, 0, 1) : 0;
        part(g, 61, 20, (int)Math.round(3 * swing) * 32, 0, 32, 25);
        part(g, 91, 21, next.inactive() ? 42 : target ? 29 : 16, 27, 9, 9);
        if (s.approaching() || s.moving() != Lane.WAIT) {
            int x, y = 35;
            if (s.approaching()) x = 32 + (int)Math.round(48 * progress);
            else if (!onSpur) x = 80 + (int)Math.round(72 * progress);
            else {
                int offset = (int)Math.round(100 * progress);
                x = 80 + Math.max(0, offset - 28);
                y += Math.min(28, offset);
            }
            part(g, x - 6, y - 3, 0, 28, 13, 6);
            if (s.waiting()) g.outline(x - 8, y - 5, 17, 10, RED);
        }
        part(g, 7, 54, next.has(BYPASS) ? 80 : 56, 22, 21, 19);
        part(g, 40, 57, next.has(UNPLUGGED) ? 80 : 56, 46, 21, 12);
        if (overKey(BYPASS)) g.outline(4, 52, 29, 22, GOLD);
        if (overKey(UNPLUGGED)) g.outline(36, 52, 29, 22, MINT);
        terminal(g, 20, FRONT_CLOSED, s.front(), next, s.waiting() && !target);
        terminal(g, 49, SIDE_CLOSED, s.side(), next, s.waiting() && target);
        keys(g, run.cam(), next);
        ticket(g, run, s, frame.phase());
    }
}
