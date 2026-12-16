package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.CraneTour.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.CraneTour;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// The six-span painted section is also a dispatch book. A near and a far
/// ticket can be edited independently. Never infer a receipt from a timer:
/// use the same OPEN step on which the real hoist relinquishes the stack.
final class CranePlate extends ProcessPlate {
    private static final int HOME_X = 18, PITCH = 28, NEAR_X = HOME_X + FIRST * PITCH;
    private static final int FAR_X = HOME_X + SECOND * PITCH, END_X = HOME_X + END * PITCH;
    private static final int HEEL = 108, LENGTH = 90;
    private static final Identifier PARTS = texture("crane_parts");
    private static final String[] FIT = {"head", "rail", "order", "store", "power"};
    private static final Component[] COUNTS = IntStream.rangeClosed(0, COPPER)
            .mapToObj(i -> Component.literal(Integer.toString(i))).toArray(Component[]::new);
    private static final Component FEED = text("crane.stock"), TAIL = text("crane.tail");
    private static final CraneTour CARD = new CraneTour(4, 2, 0, false);
    private static final CraneTour DIRECT = new CraneTour(4, 2, 0, true);
    private static final Component[] POWER = IntStream.of(0, OverheadTravel.FULL_J, OverheadTravel.EMPTY_J)
            .mapToObj(j -> Component.literal(EngineeringUnits.power(Electrical.watts(j, OverheadTravel.PERIOD))))
            .toArray(Component[]::new);

    private int prepared = -1, posted = -1;
    private CraneTour signed = CARD, tape = CARD;
    private Component[] meters;

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "replenishment", "crane.title", List.of(),
                List.of(stack(Port.LEFT, BRIDGE_CRANE_ITEM.get(), 1), stack(Port.TOP, CRANE_RAIL_ITEM.get(), END),
                        stack(Port.FRONT, CRANE_STOP_ITEM.get(), 2),
                        new Stack(Port.BOTTOM, List.of(WORKS_CRATE_ITEM.get(), Items.BARREL, PALLET_RACK_ITEM.get()), 1),
                        stack(Port.REAR, POWER_CABLE_ITEM.get(), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, CARD.energyJ(), CARD.ticks(), DIRECT.ticks()),
                text("crane.lesson"), text("crane.replay"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("crane.fit." + FIT[i])));
        }
    }

    CranePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("crane.signed"), text("crane.direct")), new Track(HEEL, 113, LENGTH));
        prepare();
    }

    private int near() { return preview().setting(0, 4); }
    private int far() { return preview().setting(1, 2); }
    private int locks() { return preview().setting(2, 0); }

    /// JEI may reattach a previous playhead after installation. Cache by
    /// settings, never by the identity of a particular screen.
    private void prepare() {
        int signature = near() * 100 + far() * 10 + locks();
        if (signature != posted) {
            signed = new CraneTour(near(), far(), locks(), false);
            posted = signature;
        }
        int layout = upgraded() ? 0 : signature;
        if (prepared == layout) return;
        prepared = layout;
        tape = upgraded() ? DIRECT : signed;
        meters = IntStream.range(0, tape.size()).mapToObj(i -> Component.literal(
                EngineeringUnits.energy(tape.beat(i).paidJ()))).toArray(Component[]::new);
    }

    @Override int keyAt(double x, double y) {
        if (upgraded()) return -1;
        int tag = Math.abs(x - NEAR_X) <= 18 ? 0 : Math.abs(x - FAR_X) <= 18 ? 1 : -1;
        if (tag < 0) return -1;
        if (y >= 19 && y < 34) return tag;
        if (y >= 59 && y < 87) return tag + 2;
        return -1;
    }

    @Override void pressKey(int key) {
        switch (key) {
            case 0 -> preview().settingAt(0, near() % 8 + 2);
            case 1 -> preview().settingAt(1, far() % 8 + 2);
            case 2, 3 -> preview().settingAt(2, locks() ^ (1 << (key - 2)));
            default -> { return; }
        }
        prepare();
        preview().cycleTicks(tape.ticks(), now());
    }

    @Override void selectUpgrade(boolean direct) {
        super.selectUpgrade(direct);
        prepare();
        preview().cycleTicks(tape.ticks(), now());
    }

    private int index(double phase) { return Math.clamp((int) (phase * tape.size()), 0, tape.size() - 1); }

    @Override Component stage(double phase) {
        prepare();
        var beat = tape.beat(index(phase));
        return text("crane." + switch (beat.travel().phase()) {
            case HOME -> "idle";
            case PICK -> "grip";
            case OUT -> beat.travel().span() == END ? "to_tail" : "stop";
            case LOWER -> "lower";
            case OPEN -> "open";
            case BACK, PARK, RELEASE, SEEK -> "return";
            case DESCEND -> "lower";
        });
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        prepare();
        int beat = index(frame.phase());
        var state = tape.beat(beat);
        float t = frame.phase() * tape.size() - beat;
        ProcessArt.text(g, FEED, HOME_X + 4, 22, 41, SILVER);
        ProcessArt.text(g, TAIL, END_X - 4, 22, 41, SILVER);
        bin(g, HOME_X, state.sourceCopper(), state.sourceIron(), false);
        bin(g, END_X, state.tailCopper(), state.tailIron(), state.punched(END));
        bay(g, 0, NEAR_X, near(), state.near(), state.punched(FIRST));
        bay(g, 1, FAR_X, far(), state.far(), state.punched(SECOND));
        hoist(g, state, t);
        strip(g, state, frame.phase(), beat);
    }

    private static void bin(GuiGraphicsExtractor g, int x, int copper, int iron, boolean light) {
        // A stack gets a visible place in the bin only after release.
        for (int i = 0; i < copper + iron; i++) {
            part(g, x - 10 + i / 4 * 7, 73 - i % 4 * 2, i < copper ? 53 : 64, 6, 5, 2);
        }
        if (x == HOME_X || x == END_X) {
            ProcessArt.text(g, COUNTS[copper], x - 6, 76, 8, GOLD);
            ProcessArt.text(g, COUNTS[iron], x + 6, 76, 8, SILVER);
        }
        if (light) g.fill(x - 12, 84, x + 12, 85, MINT);
    }

    private void bay(GuiGraphicsExtractor g, int id, int x, int goal, int stock, boolean punched) {
        boolean held = (locks() & (1 << id)) != 0;
        bin(g, x, stock, 0, punched);
        if (upgraded()) {
            ProcessArt.text(g, COUNTS[stock], x, 76, 14, SILVER);
            return;
        }
        int rim = held ? 2 : punched || overKey(id) ? 1 : stock >= goal ? 3 : 0;
        part(g, x - 16, 20, rim * 32, 16, 32, 14);
        part(g, x - 10, 24, 53, 0, 8, 4);
        ProcessArt.text(g, COUNTS[goal], x + 5, 22, 8, held ? RED : PAPER);
        ProcessArt.text(g, COUNTS[stock], x, 76, 12, held ? RED : stock >= goal ? MINT : GOLD);
        int lever = held ? 2 : overKey(id + 2) || punched ? 1 : 0;
        part(g, x + 11, 62, lever * 32, 32, 8, 8);
        if (overKey(id + 2) || held) g.fill(x - 13, 84, x + 13, 85, held ? RED : MINT);
    }

    private static void hoist(GuiGraphicsExtractor g, Beat beat, float t) {
        var car = beat.travel();
        var matrix = g.pose();
        matrix.pushMatrix();
        matrix.translate(HOME_X + PITCH * car.reach(t), 0);
        part(g, -9, 37, 0, 0, 18, 10);
        int y = 47 + Math.round(car.lowered(t) * 8);
        if (y > 47) {
            g.fill(-5, 47, -4, y, GOLD);
            g.fill(4, 47, 5, y, SILVER);
        }
        part(g, -8, y, 20, 0, 16, 5);
        int amount = beat.onHook();
        if (amount > 0) {
            // One broad ingot and its stacked edges; the exact lot rides on
            // the carriage instead of changing the scale of the hoist.
            int left = Math.min(3, amount - 1);
            int metal = beat.iron() ? 64 : 53;
            part(g, -4, y + 10 - left, metal, 0, 8, 4);
            for (int i = 0; i < left; i++) part(g, -3, y + 12 - i, metal, 6, 5, 2);
            g.fill(-4, 37, 4, 46, INK);
            ProcessArt.text(g, COUNTS[amount], 0, 37, 7, beat.iron() ? PAPER : GOLD);
        }
        int gap = car.loaded() ? 4 : 4 + Math.round(2 * (car.phase() == Phase.OPEN ? t : 1));
        part(g, -gap - 5, y + 2, 38, 0, 5, 13);
        part(g, gap, y + 2, 45, 0, 5, 13);
        matrix.popMatrix();
    }

    private void strip(GuiGraphicsExtractor g, Beat state, float phase, int beat) {
        int work = state.workJ();
        ProcessArt.text(g, POWER[work == 0 ? 0 : work == OverheadTravel.FULL_J ? 1 : 2], 127, 95, 36, MINT);
        ProcessArt.text(g, meters[beat], 173, 95, 49, PAPER);
        int left = HEEL;
        for (int i = 0; i < tape.size(); i++) {
            int right = HEEL + (i + 1) * LENGTH / tape.size();
            var point = tape.beat(i);
            int h = point.workJ() == 0 ? 1 : point.travel().loaded() ? 6 : 3;
            int ink = h == 6 ? point.iron() ? SILVER : GOLD : h == 3 ? MINT : 0xFF547083;
            g.fill(left, 117 - h, right, 117, ink);
            left = right;
        }
        int needle = HEEL + Math.round(phase * LENGTH);
        g.fill(needle, 109, needle + 1, 118, PAPER);
        g.fill(needle - 1, 108, needle + 2, 110, PAPER);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }

    private static void total(ITooltipBuilder tip, CraneTour tour) {
        tip.add(text("crane.total", EngineeringUnits.duration(Electrical.seconds(tour.ticks())),
                EngineeringUnits.energy(tour.energyJ())));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean direct, Ratings ignored) {
        tip.add(text(direct ? "crane.direct_hint" : "crane.signed_hint"));
        prepare();
        total(tip, direct ? DIRECT : signed);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == 0 || key == 1) {
            int goal = key == 0 ? near() : far();
            tip.add(text("crane.quantity", goal, goal % 8 + 2));
            tip.add(text("crane.fit.order"));
            return;
        }
        if (key >= 2) {
            tip.add(text((locks() & (1 << (key - 2))) != 0 ? "crane.enable" : "crane.hold"));
            tip.add(text("crane.station"));
            return;
        }
        if (y >= 91 && x < 106) return;
        prepare();
        if (y >= 91) {
            tip.add(text("crane.trace"));
            total(tip, tape);
            tip.add(text("crane.meter"));
        } else if (x < 38) {
            tip.add(text("crane.source"));
            tip.add(text("crane.fit.head"));
        } else if (x >= 164) {
            var last = tape.beat(tape.size() - 1);
            tip.add(text("crane.balance", last.tailCopper(), last.tailIron(), last.sourceCopper()));
            tip.add(text("crane.no_spill"));
        } else if (y >= 34 && y <= 59) {
            tip.add(text("crane.fit.rail"));
            tip.add(text("crane.energy"));
        } else tip.add(text(upgraded() ? "crane.direct_hint" : "crane.signed_hint"));
    }
}
