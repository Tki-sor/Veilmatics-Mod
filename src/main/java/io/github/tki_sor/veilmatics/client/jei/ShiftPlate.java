package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.ShiftPunches;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import io.github.tki_sor.veilmatics.simulation.ShiftFilm;
import io.github.tki_sor.veilmatics.simulation.ShiftStrip;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// A sample minute can be repaired by reopening either contact. Looking
/// up a printed card instead reads the actual immutable counters; the two
/// contacts then become shortcuts to the previous and next incident.
final class ShiftPlate extends ProcessPlate {
    private static final int CLOCK = 1, LEFT = 2, RIGHT = 3, BOTH = ShiftFilm.DRY | ShiftFilm.JAM;
    private static final int TOP_UP = 4;
    private static final int QUICK = 6, SECOND = Electrical.TICKS_PER_SECOND;
    private static final String PAPER_SLOT = "veilmatics.shift";
    private static final Component[] TITLES = {text("watch.count"), text("watch.goal"),
            text("watch.short"), text("watch.left")};
    private static final Component[] MARKS = IntStream.rangeClosed(0, 4)
            .mapToObj(i -> Component.literal("" + 15 * i)).toArray(Component[]::new);
    private static final Component[] SECONDS = IntStream.rangeClosed(0, ShiftBook.PERIOD / SECOND)
            .mapToObj(i -> Component.literal(i + " s")).toArray(Component[]::new);
    private static final Component[] CONTROLS = {text("watch.dry"), text("watch.jam"),
            text("watch.back"), text("watch.next")};
    private static final String[] SLOTS = {"clock", "row", "paper"};
    private static final int[] INK = {0xff246954, 0xff834420, 0xff98516e};
    private static final Scrubber CHART = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= 61 && x < 198 && y >= 63 && y < 117;
        }
        @Override public double fraction(double x, double y) {
            if (x < 64) return 0;
            if (x >= 196) return 1;
            int pos = (int)x - 64;
            int mark = pos / 11 * ShiftStrip.PER_BIN + Math.min(pos % 11, ShiftStrip.PER_BIN - 1);
            return ShiftStrip.point(mark) / (double)ShiftBook.PERIOD;
        }
    };

    private int chartKey = -1;
    private boolean incidents;
    private ShiftFilm film;
    private ItemStack shown = ItemStack.EMPTY;
    private Component name;
    private final Component[][] numbers = new Component[ShiftBook.BINS + 1][3];
    private final Component[] paid = new Component[ShiftBook.BINS + 1];
    private final Component[] pieces = new Component[ShiftBook.BINS + 1];

    ShiftPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("watch.goods"), text("watch.power")), CHART);
        preview().cycleTicks(ShiftBook.PERIOD / QUICK, now());
    }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "shift", "watch.title", List.of(), List.of(
                stack(Port.LEFT, ContentRegistry.SHIFT_CLOCK_ITEM.get(), 1),
                stack(Port.REAR, ContentRegistry.FLAP_BOARD_ITEM.get(), 4),
                stack(Port.RIGHT, ContentRegistry.SHIFT_CARD.get(), 1)),
                List.of(), ProcessStats.unpowered(ShiftBook.PERIOD),
                text("watch.tags"), text("watch.case"), text("watch.real"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < SLOTS.length; i++) {
            var mount = builder.addSlot(CRAFTING_STATION, 3 + 19 * i, 99);
            if (i == 2) mount.setSlotName(PAPER_SLOT);
            mount.addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("watch." + SLOTS[i])));
        }
    }

    void focus(IFocusGroup group) {
        for (var target : group.getAllFocuses()) {
            var paper = target.getTypedValue().getItemStack().orElse(ItemStack.EMPTY);
            if (!paper.is(ContentRegistry.SHIFT_CARD.get())) continue;
            var card = paper.get(ContentRegistry.SHIFT_REPORT.get());
            if (card == null || !ShiftBook.valid(card.columns())
                    || card.at(ShiftBook.MARK) == ShiftBook.RUN
                    || !ShiftStrip.valid(card.punches(), card.at(ShiftBook.AGE))) continue;
            preview().report = card;
            preview().seek(card.at(ShiftBook.AGE) / (double)ShiftBook.PERIOD, now());
            return;
        }
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return PAPER_SLOT.equals(slot.getSlotName().orElse(""));
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        if (!shown.isEmpty() && !ItemStack.matches(shown, slot.getDisplayedItemStack().orElse(ItemStack.EMPTY))) {
            slot.clearDisplayOverrides();
            slot.createDisplayOverrides().add(shown);
        }
    }

    private boolean signed() { return preview().report != null; }
    private int stops() { return preview().setting(0, BOTH); }
    private int speed() { return preview().setting(1, QUICK); }
    private ShiftFilm film() {
        var card = preview().report;
        int key = card != null ? 4 : stops();
        if (key == chartKey) return film;
        chartKey = key;
        if (card != null) {
            film = new ShiftFilm(card.columns(), card.punches());
            shown = new ItemStack(ContentRegistry.SHIFT_CARD.get());
            shown.set(ContentRegistry.SHIFT_REPORT.get(), card);
            name = BuiltInRegistries.ITEM.getOptional(card.product())
                    .filter(item -> !item.getDefaultInstance().isEmpty())
                    .map(item -> item.getDefaultInstance().getHoverName()).orElse(text("watch.none"));
        } else {
            film = ShiftFilm.example(key);
            name = ContentRegistry.ETCHED_CRYSTAL.get().getDefaultInstance().getHoverName();
        }
        incidents = film.find(-1, 1) >= 0;
        for (int n = 0; n <= ShiftBook.BINS; n++) {
            int t = n * ShiftBook.WIDTH;
            int count = film.counted(t);
            numbers[n][0] = Component.literal(Integer.toString(count));
            numbers[n][1] = Component.literal(Integer.toString(film.target()));
            numbers[n][2] = Component.literal(Integer.toString(Math.max(0, film.target() - count)));
            paid[n] = text("watch.grid", EngineeringUnits.energy(film.energy(t)));
            pieces[n] = text("watch.summary", name, count, film.others(t));
        }
        return film;
    }

    @Override Component displayTitle() { return text(signed() ? "watch.real_title" : "watch.title"); }

    @Override int keyAt(double x, double y) {
        if (x >= 131 && x < 164 && y >= 22 && y < 48) return TOP_UP;
        if (x >= 3 && x < 56 && y >= 74 && y < 94) return x < 29 ? LEFT : RIGHT;
        return Math.hypot(x - 29, y - 47) <= 25 ? CLOCK : -1;
    }

    private static int tick(double phase) {
        return Math.clamp((int)Math.round(phase * ShiftBook.PERIOD), 0, ShiftBook.PERIOD);
    }

    @Override void pressKey(int key) {
        if (key == TOP_UP) {
            var report = film();
            MachineBook.open(Machine.INTERLOCK.recipeId("lot_gate"), target -> {
                if (target instanceof LotPlate gate) gate.fromShift(preview(),
                        report.target(), report.counted(report.age()));
            });
            return;
        }
        if (key == CLOCK) {
            preview().settingAt(1, speed() == QUICK ? 1 : QUICK);
            preview().cycleTicks(ShiftBook.PERIOD / speed(), now());
        } else if (!signed()) {
            preview().settingAt(0, stops() ^ (key == LEFT ? ShiftFilm.DRY : ShiftFilm.JAM));
        } else {
            int elapsed = tick(preview().frame(now()).phase());
            int at = elapsed >= film().age() ? ShiftStrip.SIZE - 1 : elapsed / ShiftStrip.SPACING;
            int next = film().find(at, key == LEFT ? -1 : 1);
            if (next >= 0) preview().seek(ShiftStrip.point(next) / (double)ShiftBook.PERIOD, now());
        }
    }

    @Override Component inspectionLabel(double phase) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(tick(phase))));
    }

    @Override Component stage(double phase) {
        var record = film();
        int t = tick(phase);
        if (t > record.age()) return text("watch.blank");
        if (t == record.age()) return Component.translatable("status.veilmatics.shift_clock.mark." + record.verdict());
        int mark = record.observed(t / ShiftStrip.SPACING);
        if (!signed()) return text(mark == ShiftStrip.JAM ? "watch.tray" : mark == ShiftStrip.DRY
                ? "watch.empty" : "watch.working");
        return ShiftPunches.state(record.model(), mark);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var record = film();
        int cursor = tick(frame.phase());
        int elapsed = Math.min(cursor, record.age());
        int n = record.stampedThrough(elapsed);
        int count = record.counted(elapsed);
        hand(g, elapsed / (double)ShiftBook.PERIOD, 16, 0xff203744);
        hand(g, Math.min(1, count / (double)record.target()), 11, 0xffc64328);
        g.fill(27, 45, 32, 50, 0xff904a24);
        g.fill(28, 46, 31, 49, 0xffffc768);
        g.fill(29, 47, 30, 48, 0xff5b3625);
        g.fill(20, 57, 39, 63, 0xff101c22);
        ProcessArt.text(g, speed() == QUICK ? QUICK_MARK : LIVE_MARK, 29, 55, 14, overKey(CLOCK) ? GOLD : MINT);
        for (int i = 0; i < 2; i++) {
            int x = 16 + i * 26;
            boolean armed = signed() ? incidents : (stops() & 1 << i) != 0;
            int ink = overKey(i == 0 ? LEFT : RIGHT) ? PAPER : !armed ? SILVER : i == 0 ? MINT : GOLD;
            ProcessArt.text(g, CONTROLS[i + (signed() ? 2 : 0)], x, 79, 21, ink);
            if (armed) g.fill(x - 7, 89, x + 8, 90, ink);
        }
        for (int i = 0; i < 4; ++i) {
            int x = 77 + 35 * i;
            ProcessArt.text(g, TITLES[i], x, 24, 30, SILVER);
            Component quantity = i == 3 ? SECONDS[Math.ceilDiv(ShiftBook.PERIOD - elapsed, SECOND)] : numbers[n][i];
            int tint = switch (i) {
                case 0 -> MINT;
                case 2 -> count >= record.target() ? MINT : GOLD;
                case 3 -> record.age() < ShiftBook.PERIOD && elapsed == record.age() ? RED : SILVER;
                default -> PAPER;
            };
            ProcessArt.text(g, quantity, x, 35, 26, tint);
            g.fill(x - 14, 39, x + 14, 40, 0x5407141a);
        }
        int shade = overKey(TOP_UP) ? PAPER : GOLD;
        g.fill(157, 44, 162, 45, shade);
        g.fill(160, 43, 161, 46, shade);
        if (overKey(TOP_UP)) g.fill(132, 46, 163, 47, shade);
        ProcessArt.text(g, upgraded() ? paid[n] : pieces[n], 129, 53, 129, 0xff4a3427);
        int high = record.peak(upgraded());
        int full = record.stampedThrough(record.age());
        for (int i = 0; i < full; ++i) {
            int x = 65 + i * 11;
            int units = record.at(upgraded() ? ShiftBook.JOULES : ShiftBook.PIECES, i);
            int other = upgraded() ? 0 : record.at(ShiftBook.OTHER, i);
            int top = 93 - Math.ceilDiv((units + other) * 26, high);
            int base = 93 - Math.ceilDiv(units * 26, high);
            if (units > 0) {
                int color = upgraded() ? INK[1] : INK[0];
                g.fill(x, base, x + 8, 93, color);
                g.fill(x + 1, base, x + 8, base + 1, upgraded() ? 0xffdf9445 : 0xff4c9e87);
            }
            if (other > 0) g.fill(x, top, x + 8, Math.max(top + 1, base), INK[2]);
            if (i >= n && top < 93) g.fill(x, top, x + 8, 93, 0x8cf2dcab);
        }
        for (int i = 0; i < ShiftStrip.SIZE; ++i) {
            int x = 64 + i + i / ShiftStrip.PER_BIN;
            int mark = record.observed(i);
            int height = mark == 0 ? 1 : ShiftStrip.alert(mark) ? 7 : 3;
            g.fill(x, 102 - height, x + 1, 102, ShiftPunches.color(mark));
        }
        if (record.age() < ShiftBook.PERIOD) {
            int start = 64 + record.age() * 132 / ShiftBook.PERIOD;
            for (int x = start; x < 196; x += 3) g.fill(x, 66, x + 1, 103, 0x34614532);
        }
        for (int i = 0; i < 5; ++i)
            ProcessArt.text(g, MARKS[i], Math.clamp(64 + i * 33, 69, 189), 105, 13, 0xff745136);
        int pin = 64 + cursor * 132 / ShiftBook.PERIOD;
        g.fill(pin, 63, pin + 1, 105, 0xffb9331f);
        g.fill(pin - 2, 63, pin + 3, 65, 0xff6c3221);
        g.fill(pin - 1, 65, pin + 2, 66, 0xffc0402c);
    }

    private static final Component QUICK_MARK = Component.literal("×" + QUICK);
    private static final Component LIVE_MARK = Component.literal("×1");

    private static void hand(GuiGraphicsExtractor g, double turn, int radius, int shade) {
        double cos = Math.cos(turn * Math.TAU), sin = Math.sin(turn * Math.TAU);
        for (int t = -2; t < radius; t++) {
            int x = 29 + (int)Math.round(t * sin), y = 47 - (int)Math.round(t * cos);
            g.fill(x, y, x + 2, y + 2, shade);
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean power, Ratings readings) {
        tip.add(text(power ? "watch.charged" : "watch.primary"));
        tip.add(text("watch.signed"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        int t = tick(phase);
        var record = film();
        if (t > record.age()) {
            tip.add(text("watch.truncated"));
            return;
        }
        int i = Math.min(ShiftBook.BINS - 1, t / ShiftBook.WIDTH);
        if (t == record.age() && t > 0) i = (t - 1) / ShiftBook.WIDTH;
        tip.add(text("watch.span", i * 5, EngineeringUnits.number(Electrical.seconds(
                Math.min((i + 1) * ShiftBook.WIDTH, record.age())))));
        tip.add(text("watch.bar", record.at(ShiftBook.PIECES, i), record.at(ShiftBook.OTHER, i),
                record.at(ShiftBook.JOBS, i), EngineeringUnits.energy(record.at(ShiftBook.JOULES, i))));
        int mark = record.observed(t / ShiftStrip.SPACING);
        if (mark != 0 && ShiftStrip.alert(mark) && signed()) tip.add(ShiftPunches.port(record.model(), mark));
        if (mark == 0 && t < record.age()) tip.add(text("watch.unseen"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == TOP_UP) {
            var report = film();
            tip.add(text("lot.forward", Math.max(0, report.target() - report.counted(report.age()))));
            tip.add(text("lot.final"));
            return;
        }
        if (key == CLOCK) {
            tip.add(text("watch.hands"));
            tip.add(text("watch.speed", speed()));
        } else if (key == LEFT || key == RIGHT) {
            if (signed()) tip.add(text(film().find(-1, 1) == -1 ? "watch.no_events" : "watch.jump"));
            else {
                tip.add(text(key == LEFT ? "watch.dry_time" : "watch.jam_time"));
                tip.add(text((stops() & (key == LEFT ? ShiftFilm.DRY : ShiftFilm.JAM)) != 0
                        ? "watch.repair" : "watch.break"));
            }
        } else if (x >= 60 && y <= 62) {
            tip.add(text("watch.row"));
            tip.add(text("watch.signed"));
            if (signed()) tip.add(Component.translatable("status.veilmatics.shift_clock.mark." + film().verdict()));
        }
    }
}
