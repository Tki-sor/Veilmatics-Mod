package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.HoistChain.DEEP;
import static io.github.tki_sor.veilmatics.simulation.HoistChain.SHALLOW;
import static io.github.tki_sor.veilmatics.simulation.HoistRun.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.HookRuler;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HoistRun;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// Manual plumb gauges flank the runway. The left bank sets the pickup;
/// the right sets the receiving height. A stopped receipt keeps the only
/// tray stack on the grab, without an animation-only copy in either frame.
final class WinchPlate extends ProcessPlate {
    private static final int HOME = 30, SPAN = 22, START = HOME + SPAN * FROM, END = HOME + SPAN * TO;
    private static final int[] LEGS = {-9, 7};
    private static final int TIMELINE = 108, TRACK = 90;
    private static final int SLATE = 0xFF1A303B, DARK = 0xFF0E1C24, RIM = 0xFF3F5E6C;
    private static final Identifier PARTS = texture("crane_parts");
    private static final HoistRun LIVE = new HoistRun(3, 5, false), BLOCKED = new HoistRun(3, 5, true);
    private static final String[] SOCKETS = { "drive", "track", "sign", "link", "bay" };
    private static final Component[] NUMBERS = IntStream.rangeClosed(0, DEEP)
            .mapToObj(i -> Component.literal(Integer.toString(i))).toArray(Component[]::new);

    private HoistRun run = LIVE;
    private int signature = -1;
    private Component[] used;
    private Component cycle, entry, release;

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "drop_gauge", "winch.title", List.of(),
                List.of(stack(Port.LEFT, BRIDGE_CRANE_ITEM.get(), 1), stack(Port.TOP, CRANE_RAIL_ITEM.get(), TO),
                        stack(Port.FRONT, CRANE_STOP_ITEM.get(), 2), stack(Port.REAR, Items.IRON_CHAIN, 1),
                        new Stack(Port.BOTTOM, List.of(TRANSFER_TRAY_ITEM.get(), WORKS_CRATE_ITEM.get(),
                                PALLET_RACK_ITEM.get(), Items.BARREL), 2)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, LIVE.energyJ(), LIVE.ticks(), BLOCKED.ticks()),
                text("winch.lesson"), text("winch.replay"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < SOCKETS.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + 20 * i, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("winch.fit." + SOCKETS[i])));
        }
    }

    WinchPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("winch.clear"), text("winch.hold")), new Track(TIMELINE, 113, TRACK));
        prepare();
    }

    private static Component clock(int ticks) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks)));
    }

    private int source() { return preview().setting(0, 3); }
    private int target() { return preview().setting(1, 5); }

    private void prepare() {
        int key = source() * 100 + target() * 10 + (upgraded() ? 1 : 0);
        if (signature == key) return;
        run = new HoistRun(source(), target(), upgraded());
        signature = key;
        cycle = clock(run.ticks());
        entry = clock(run.pickupTick());
        release = clock(run.arrivalTick());
        used = IntStream.range(0, run.size()).mapToObj(i -> Component.literal(
                EngineeringUnits.energy(run.beat(i).usedJ()))).toArray(Component[]::new);
    }

    @Override void selectUpgrade(boolean delayed) {
        super.selectUpgrade(delayed);
        prepare();
        preview().cycleTicks(run.ticks(), now());
    }

    private static int center(int drop) { return 47 + 11 * (drop - SHALLOW); }

    @Override int keyAt(double x, double y) {
        if ((x >= 2 && x < 22 || x >= 182 && x < 202) && y >= 42 && y < 86)
            return (x < 22 ? 0 : 4) + (int) (y - 42) / 11;
        if (y >= 19 && y < 31 && Math.abs(x - START) < 13) return 8;
        if (y >= 19 && y < 31 && Math.abs(x - END) < 13) return 9;
        if (x >= 94 && x < 141 && y >= 47 && y < 59) return 10;
        if (x >= 94 && x < 141 && y >= 62 && y < 74) return 11;
        if (x >= 94 && x < 141 && y >= 77 && y < 91) return 12;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key >= 0 && key < 8) preview().settingAt(key / 4, SHALLOW + key % 4);
        else if (key == 8 || key == 9) {
            int old = key == 8 ? source() : target();
            preview().settingAt(key - 8, old == DEEP ? SHALLOW : old + 1);
        } else if (key == 10 || key == 11) {
            prepare();
            int tick = key == 10 ? run.pickupTick() : run.arrivalTick();
            preview().seek((tick + .01) / run.ticks(), now());
            return;
        } else if (key == 12) {
            var plate = HookRuler.reading();
            if (plate == null) return;
            preview().settingAt(plate.pickup() ? 0 : 1, plate.depth());
        } else return;
        prepare();
        preview().cycleTicks(run.ticks(), now());
    }

    private int index(double phase) { return Math.clamp((int) (phase * run.size()), 0, run.size() - 1); }

    @Override Component stage(double phase) {
        prepare();
        var beat = run.beat(index(phase));
        if (beat.waiting()) return text("winch.full");
        return text("winch." + switch (beat.car().phase()) {
            case RELEASE, SEEK -> "seek";
            case DESCEND -> "descend";
            case PICK -> "pick";
            case OUT -> "haul";
            case LOWER -> "lower";
            case OPEN -> "open";
            case PARK, BACK, ABORT, HOME -> "park";
        });
    }

    static void sheet(GuiGraphicsExtractor g, MachineRecipe ignored) {
        g.fill(0, 0, 204, 122, DARK);
        g.fill(0, 19, 204, 91, SLATE);
        for (int y = 24; y < 91; y += 5) {
            for (int x = 7; x < 204; x += 11) g.fill(x, y, x + 1, y + 1, 0xFF344C55);
        }
        // A cutaway of a truss, with the moving surface below its bottom flange.
        for (int x = 18; x < 184; x += 11) {
            for (int i = 0; i < 4; i++) {
                g.fill(x + 1 + i, 26 + i, x + 3 + i, 27 + i, RIM);
                g.fill(x + 8 - i, 26 + i, x + 10 - i, 27 + i, RIM);
            }
        }
        g.fill(16, 25, 187, 26, SILVER);
        g.fill(16, 30, 187, 32, RIM);
        g.fill(16, 32, 187, 33, PAPER);
        g.fill(0, 91, 204, 92, RIM);
        for (int i = 0; i < 5; i++) {
            int x = 2 + 20 * i;
            g.fill(x, 95, x + 19, 115, RIM);
            g.fill(x + 1, 96, x + 18, 114, DARK);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        prepare();
        int index = index(frame.phase());
        var beat = run.beat(index);
        float t = frame.phase() * run.size() - index;
        rack(g, true, source(), beat.owner() == Owner.SOURCE, false);
        rack(g, false, target(), beat.owner() == Owner.RECEIVER, beat.waiting());
        punch(g, 47, 10, MINT, entry);
        punch(g, 62, 11, GOLD, release);
        var reading = HookRuler.reading();
        punch(g, 77, 12, reading == null ? RIM : reading.pickup() ? MINT : GOLD,
                reading == null ? text("winch.no_card")
                        : text(reading.pickup() ? "winch.blue" : "winch.brass", reading.depth()));
        trolley(g, beat, t);
        chart(g, index, frame.phase());
    }

    private void rack(GuiGraphicsExtractor g, boolean source, int selected, boolean occupied, boolean blocked) {
        int selector = source ? 3 : 183;
        int bay = source ? START : END;
        int accent = source ? MINT : GOLD;
        for (int d = SHALLOW; d <= DEEP; d++) {
            int y = center(d);
            boolean on = d == selected;
            boolean over = overKey((source ? 0 : 4) + d - SHALLOW);
            g.fill(selector, y - 5, selector + 18, y + 5, over ? PAPER : on ? accent : DARK);
            ProcessArt.text(g, NUMBERS[d], selector + 9, y - 4, 12, over || on ? INK : SILVER);
            int l = source ? selector + 19 : bay + 14, r = source ? bay - 13 : selector - 1;
            g.fill(l, y + 1, r, y + 2, on ? accent : RIM);
        }
        int y = center(selected);
        int tint = blocked ? RED : accent;
        g.fill(bay - 10, 20, bay + 10, 28, DARK);
        g.fill(bay - 9, 21, bay + 9, 23, overKey(source ? 8 : 9) ? PAPER : accent);
        for (int i = 0; i < selected; i++) g.fill(bay - 7 + i * 3, 23, bay - 5 + i * 3, 27, accent);
        g.fill(bay - 12, y + 1, bay + 12, y + 6, DARK);
        g.fill(bay - 12, y + 1, bay + 12, y + 2, tint);
        for (int side : LEGS) {
            g.fill(bay + side, y + 2, bay + side + 2, 91, RIM);
            g.fill(bay + side, y + 2, bay + side + 1, y + 4, SILVER);
        }
        if (occupied) trays(g, bay, y);
        if (blocked) {
            for (int i = 0; i < 5; i++) g.fill(bay - 10 + 4 * i, y + 2, bay - 8 + 4 * i, y + 5, RED);
            g.fill(bay - 13, y - 4, bay - 11, y + 2, RED);
            g.fill(bay + 11, y - 4, bay + 13, y + 2, RED);
        }
    }

    private void punch(GuiGraphicsExtractor g, int y, int id, int tint, Component stamp) {
        g.fill(94, y, 141, y + 12, overKey(id) ? RIM : DARK);
        g.fill(95, y + 1, 97, y + 11, tint);
        ProcessArt.text(g, stamp, 119, y + 2, 40, id != 12 || tint != RIM ? PAPER : SILVER);
    }

    private static void trays(GuiGraphicsExtractor g, int x, int bottom) {
        g.fill(x - 5, bottom - 7, x + 5, bottom + 1, DARK);
        for (int i = 0; i < 4; i++) {
            int y = bottom - 2 * i;
            g.fill(x - 5, y, x + 5, y + 1, SILVER);
            g.fill(x - 3, y, x + 3, y + 1, i == 3 ? GOLD : MINT);
        }
    }

    private static void trolley(GuiGraphicsExtractor g, Beat beat, float t) {
        var peak = beat.car();
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(HOME + peak.reach(t) * SPAN, 0);
        g.blit(GuiPipeline.TEXTURED, PARTS, -9, 24, 0, 0, 18, 10, 128, 64);
        int cross = 34 + Math.round(beat.vertical(t) * (11F / 16));
        if (cross > 34) {
            g.fill(-5, 34, -4, cross + 1, GOLD);
            g.fill(4, 34, 5, cross + 1, SILVER);
        }
        int grip = 9 - Math.round(3 * beat.grip(t));
        g.fill(-grip - 1, cross, grip + 1, cross + 2, SILVER);
        g.fill(-grip, cross + 2, grip, cross + 3, RIM);
        g.fill(-grip - 1, cross + 1, -grip + 1, cross + 8, GOLD);
        g.fill(grip - 1, cross + 1, grip + 1, cross + 8, GOLD);
        if (beat.owner() == Owner.HOOK) trays(g, 0, cross + 7);
        if (beat.waiting()) g.fill(-7, 25, 7, 27, RED);
        pose.popMatrix();
    }

    private void chart(GuiGraphicsExtractor g, int beat, float phase) {
        ProcessArt.text(g, used[beat], 129, 95, 42, PAPER);
        ProcessArt.text(g, cycle, 175, 95, 43, MINT);
        for (int i = 0; i < run.size(); i++) {
            var tick = run.beat(i);
            int x = TIMELINE + i * TRACK / run.size();
            int edge = TIMELINE + (i + 1) * TRACK / run.size();
            int height = tick.drawnJ() == 0 ? 1 : tick.drawnJ() == OverheadTravel.FULL_J ? 7 : 3;
            int color = tick.waiting() ? RED : height == 7 ? GOLD : height == 3 ? MINT : RIM;
            g.fill(x, 117 - height, edge, 117, color);
        }
        int cursor = TIMELINE + Math.round(phase * TRACK);
        g.fill(cursor, 109, cursor + 1, 119, PAPER);
        g.fill(cursor - 1, 108, cursor + 2, 110, PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean delayed, Ratings ignored) {
        prepare();
        tip.add(text(delayed ? "winch.full_hint" : "winch.clear_hint"));
        int ticks = run.ticks() + (delayed ? DELAY_TICKS : 0) - (upgraded() ? DELAY_TICKS : 0);
        tip.add(text("crane.total", clock(ticks), EngineeringUnits.energy(run.energyJ())));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x < 104 && y >= 92) return;
        prepare();
        int key = keyAt(x, y);
        if (key == 10 || key == 11) {
            tip.add(text(key == 10 ? "winch.pick_time" : "winch.sign_time", key == 10 ? entry : release));
            tip.add(text("winch.jump"));
        } else if (key == 12) {
            tip.add(text("winch.read"));
            tip.add(text("winch.local"));
        } else if (y >= 92) {
            tip.add(text("winch.trace"));
            tip.add(text("crane.total", cycle, EngineeringUnits.energy(run.energyJ())));
            tip.add(text("winch.credit"));
        } else {
            boolean origin = x < 112;
            int depth = key >= 0 && key < 8 ? SHALLOW + key % 4 : origin ? source() : target();
            tip.add(text(origin ? "winch.pick_height" : "winch.drop_height", depth, depth - 1));
            tip.add(text(origin ? "winch.hoist" : "winch.rewind"));
            tip.add(text("winch.gauge"));
        }
    }
}
