package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.TraceInk;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.TraceRollItem;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.Splice;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Playback;
import io.github.tki_sor.veilmatics.simulation.TraceExamples;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;


/// One trace, two spindles. Follow a dosing contact with another delayed
/// output or combine both on the same terminal. Nothing here spends paper.
final class EchoPlate extends ProcessPlate {
    private static final String INPUT = "veilmatics.echo.original", PRODUCT = "veilmatics.echo.copy";
    private static final int SOURCE = 1, PEN = 2, FLIP = 3, PIN = 4, ADVANCE = 8;
    private static final int X = 38, W = 128, Y = 47, STRIDE = 11, RAIL = 77, SPACING = 11;
    private static final Component[] TAGS = {text("trace.water"), text("trace.belt"), text("echo.mine")};
    private static final Component[] SIDE = IntStream.range(0,4)
            .mapToObj(i -> Component.translatable("chart.veilmatics.pin." + i)).toArray(Component[]::new);
    private static final Component[] NUM = IntStream.rangeClosed(0, 15)
            .mapToObj(i -> Component.literal(Integer.toString(i))).toArray(Component[]::new);
    private static final Component A = Component.literal("A"), B = Component.literal("B");
    private static final Scrubber TRACK = new Scrubber() {
        @Override public boolean contains(double x, double y) { return x >= X - 2 && x <= X + W + 1 && y >= 44 && y < 95; }
        @Override public double fraction(double x, double y) { return Math.clamp((x - X) / (W - 1), 0, 1); }
    };

    private TraceRoll pattern = TraceRoll.BLANK;
    private ItemStack sample = ItemStack.EMPTY, result = ItemStack.EMPTY;
    private int serial = -1;
    private Splice plan;
    private Splice.Cut output;
    private TraceInk chart;
    private Playback read;
    private Component delay, selection;

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "echo", "echo.title", List.of(stack(Port.TOP, Items.PAPER, 1)),
                List.of(stack(Port.LEFT, ContentRegistry.TRACE_ROLL.get(), 1),
                        stack(Port.REAR, ContentRegistry.TAPE_SPLICER_ITEM.get(), 1),
                        stack(Port.FRONT, ContentRegistry.TAPE_DECK_ITEM.get(), 1)),
                List.of(stack(Port.RIGHT, ContentRegistry.TRACE_ROLL.get(), 1)),
                ProcessStats.unpowered(TraceExamples.WATER.ticks() + 8),
                text("echo.intro"), text("echo.safe"));
    }

    private static ItemStack roll(TraceRoll sheet) {
        var stack = new ItemStack(ContentRegistry.TRACE_ROLL.get());
        stack.set(ContentRegistry.CONTACT_CHART.get(), sheet);
        return stack;
    }

    private static Splice program(TraceRoll source, int pen, int destination, boolean flip, boolean join, int gap) {
        return new Splice(
                new Splice.Trim(0, source.changes(), (4 - pen) & 3, false, 1 << pen, true),
                new Splice.Trim(0, source.changes(), (destination - pen) & 3, flip, 1 << pen, true),
                join ? Splice.Order.AB : Splice.Order.MIX, gap);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var source = TraceExamples.WATER;
        var deck = new Playback(source, 1);
        var product = program(source, 0, 1, false, false, 4).cut(deck, deck);
        builder.addSlot(CRAFTING_STATION, 6, 24).setSlotName(INPUT).add(roll(source))
                .addRichTooltipCallback(ProcessLayout.hint(text("echo.scan")));
        builder.addInputSlot(83, 24).add(new ItemStack(Items.PAPER))
                .addRichTooltipCallback(ProcessLayout.hint(text("echo.cost")));
        builder.addSlot(CRAFTING_STATION, 111, 24).addItemStacks(recipe.kept().get(1).displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("echo.trim")));
        builder.addOutputSlot(145, 24).setSlotName(PRODUCT).add(roll(product.roll()))
                .addRichTooltipCallback(ProcessLayout.hint(text("echo.print")));
        builder.addSlot(CRAFTING_STATION, 181, 24).addItemStacks(recipe.kept().get(2).displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("trace.slot.play")));
    }

    EchoPlate(MachineRecipe recipe) { super(recipe, new Modes(text("echo.mix"), text("echo.join")), TRACK); }

    /// No silent trimming. When both full-length copies do not fit, the
    /// operator should cut a shorter segment in the editor first.
    void focus(IFocusGroup focuses) {
        for (var focus : focuses.getAllFocuses()) {
            if (focus.getRole() == RecipeIngredientRole.OUTPUT) continue;
            var stack = focus.getTypedValue().getItemStack().orElse(ItemStack.EMPTY);
            if (!stack.is(ContentRegistry.TRACE_ROLL.get())) continue;
            var record = TraceRollItem.read(stack);
            if (record.blank() || record.end() == TraceRoll.End.SAMPLE) continue;
            var deck = new Playback(record, 1);
            if (deck.ticks() * 2 + Splice.longestRest() > TraceRoll.DURATION
                    || deck.length() * 2 + 1 > TraceRoll.CAPACITY) continue;
            preview().chart = record;
            preview().settingAt(0, 2);
            return;
        }
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        String key = slot.getSlotName().orElse("");
        return INPUT.equals(key) || PRODUCT.equals(key);
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        var actual = INPUT.equals(slot.getSlotName().orElse("")) ? sample : result;
        if (ItemStack.matches(slot.getDisplayedItemStack().orElse(ItemStack.EMPTY), actual)) return;
        slot.clearDisplayOverrides();
        slot.createDisplayOverrides().add(actual);
    }

    private int source() { return preview().setting(0, 0); }
    private int group() { return preview().setting(1, 4); }
    private int pen() { return group() & 3; }
    private int destination() { return group() >>> 2 & 3; }
    private boolean reversed() { return (group() & 16) != 0; }
    private int notch() { return preview().setting(2, 4); }
    private static Component duration(int ticks) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks)));
    }

    private void prepare() {
        var original = source() == 2 ? preview().chart : source() == 1 ? TraceExamples.BELT : TraceExamples.WATER;
        int code = (group() << 4) | (notch() << 1) | (upgraded() ? 1 : 0);
        if (pattern == original && code == serial) return;
        serial = code;
        pattern = original;
        plan = program(original, pen(), destination(), reversed(), upgraded(), notch());
        var sourceHead = new Playback(original, 1);
        output = plan.cut(sourceHead, sourceHead);
        read = new Playback(output.roll(), 1);
        chart = new TraceInk(read, W, STRIDE, 8);
        sample = roll(original);
        result = roll(output.roll());
        selection = text("echo.pen", SIDE[pen()]);
        delay = duration(plan.rest());
        preview().cycleTicks(read.ticks(), now());
    }

    @Override int keyAt(double x, double y) {
        if (x >= 26 && x < 78 && y >= 21 && y < 43) return SOURCE;
        if (x >= 4 && x < 34 && y >= 45 && y < 94) return y < 69 ? PEN : FLIP;
        if (x >= 170 && x < 201 && y >= 45 && y < 89) return PIN + (int)((y - 45) / 11);
        if (x >= 5 && x < 68 && y >= 98 && y < 119) return PEN;
        if (x >= 162 && x < 201 && y >= 98 && y < 119) return ADVANCE;
        return -1;
    }

    @Override boolean regulator(double x, double y) { return x >= 70 && x < 162 && y >= 98 && y < 119; }

    @Override void adjust(double x, double y) {
        preview().settingAt(2, Math.clamp((int)Math.round((x - RAIL) / SPACING), 0, Splice.notchCount() - 1));
        prepare();
    }

    @Override void pressKey(int key) {
        if (key == SOURCE) preview().settingAt(0, (source() + 1) % (preview().chart.blank() ? 2 : 3));
        else if (key == PEN) preview().settingAt(1, group() & ~3 | (pen() + 1) & 3);
        else if (key == FLIP) preview().settingAt(1, group() ^ 16);
        else if (key == ADVANCE) preview().settingAt(2, (notch() + 1) % Splice.notchCount());
        else preview().settingAt(1, group() & ~12 | (key - PIN) << 2);
        prepare();
    }

    @Override void describeMode(ITooltipBuilder tip, boolean join, Ratings ratings) {
        tip.add(text(join ? "echo.serial" : "echo.parallel"));
    }

    private static int x(int t, int ticks) { return X + Math.round((W - 1f) * t / ticks); }
    private int at(double phase) { return (int)Math.floor(phase * read.ticks()); }

    @Override Component inspectionLabel(double phase) {
        prepare();
        return duration(at(phase));
    }

    @Override Component stage(double phase) {
        prepare();
        int t = at(phase);
        if (t >= read.ticks()) return text("trace.release");
        if (t < output.secondStart()) return text(t >= output.firstEnd() ? "echo.rest" : "echo.a");
        return text(t < output.firstEnd() ? "echo.both" : "echo.b");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        prepare();
        int tick = at(frame.phase()), index = read.indexAt(tick), live = read.drive(index, 0);
        int a = x(output.firstEnd(), read.ticks()), b = x(output.secondStart(), read.ticks());
        int focus = -1;
        for (int i = 0; i < 4; i++) if (overKey(PIN + i)) focus = i;
        chart.draw(g, X, Y, focus);
        if (a != b) g.fill(Math.min(a, b), 45, Math.max(a, b), 90, a < b ? 0x388a5423 : 0x23058377);
        int point = x(tick, read.ticks());
        g.fill(X, 44, a + 1, 46, 0xff22715e);
        g.fill(b, 89, X + W, 91, 0xffa85c28);
        g.fill(point, 45, point + 1, 91, 0xff7b351d);
        g.fill(point - 2, 42, point + 3, 45, 0xff6c3223);
        g.fill(point - 1, 42, point + 2, 44, GOLD);
        for (int i = 0; i < 4; i++) {
            int level = Playback.strength(live, i);
            int y = 45 + i * STRIDE;
            int tint = TraceInk.light(i);
            int v = y + 10 - level * 8 / 15;
            g.fill(point - 1, v - 1, point + 2, v + 2, 0xff2a2121);
            g.fill(point, v, point + 1, v + 1, tint);
            if (focus == i) g.fill(171, y, 199, y + 11, 0xff244b4d);
            if (destination() == i) g.fill(170, y + 1, 172, y + 10, GOLD);
            if (i == 0) g.fill(172, y + 1, 174, y + 10, MINT);
            ProcessArt.text(g, SIDE[i], 179, y + 1, 10, level != 0 || focus == i ? tint : SILVER);
            ProcessArt.text(g, NUM[level], 191, y + 1, 12, level != 0 ? PAPER : SILVER);
        }
        ProcessArt.text(g, TAGS[source()], 51, 28, 43, overKey(SOURCE) ? GOLD : PAPER);
        spool(g, 57, A, tick < output.firstEnd(), MINT, overKey(PEN), frame.phase());
        spool(g, 81, B, tick >= output.secondStart() && index >= 0, GOLD, overKey(FLIP),
                reversed() ? 1 - frame.phase() : frame.phase());
        ProcessArt.text(g, selection, 36, 104, 51, overKey(PEN) ? GOLD : MINT);
        ProcessArt.text(g, delay, 182, 104, 32, adjusting() || overKey(ADVANCE) ? PAPER : GOLD);
        int peg = RAIL + SPACING * notch();
        g.fill(RAIL, 108, peg + 1, 110, GOLD);
        g.fill(peg - 4, 101, peg + 5, 116, 0xff592d21);
        g.fill(peg - 3, 102, peg + 4, 115, 0xffcc7e43);
        g.fill(peg - 3, 102, peg + 4, 104, GOLD);
        g.fill(peg, 104, peg + 1, 113, PAPER);
        if (output.tied() != 0) g.fill(a - 2, 90, a + 3, 94, 0xffff764e);
    }

    private void spool(GuiGraphicsExtractor g, int y, Component title, boolean running, int color,
                       boolean hover, float phase) {
        ProcessArt.text(g, title, 18, y - 4, 9, hover ? PAPER : running ? color : SILVER);
        float theta = running ? phase * 4 * (float)Math.TAU : 0;
        int u = 18 + Math.round((float)Math.cos(theta) * 7), v = y + Math.round((float)Math.sin(theta) * 7);
        g.fill(u - 1, v - 1, u + 1, v + 1, running ? PAPER : color);
        if (y == 81 && reversed()) g.fill(28, y - 1, 32, y + 1, 0xffff7456);
    }

    @Override void describeProcess(ITooltipBuilder tip, double u, double v) {
        prepare();
        int key = keyAt(u, v);
        if (key == SOURCE) {
            tip.add(TAGS[source()]);
            tip.add(text("echo.next"));
        } else if (key == PEN) {
            tip.add(selection);
            tip.add(text("echo.pick"));
        } else if (key == FLIP) {
            tip.add(text(reversed() ? "echo.reversed" : "echo.normal"));
            tip.add(text("echo.flip"));
        } else if (key == ADVANCE || regulator(u, v)) {
            tip.add(text(upgraded() ? "echo.between" : "echo.after", delay));
            tip.add(text("echo.pass", duration(output.ticks()), output.points()));
            if (output.tied() != 0) tip.add(text("echo.tie"));
        } else if (key >= PIN && key < ADVANCE) {
            tip.add(text("echo.route", SIDE[key - PIN]));
            tip.add(text("echo.tie_help"));
        }
    }
}
