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
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import io.github.tki_sor.veilmatics.simulation.LotTrial;
import io.github.tki_sor.veilmatics.simulation.LotTicket;
import io.github.tki_sor.veilmatics.server.LotGateBlock;
import io.github.tki_sor.veilmatics.server.ShiftCardItem;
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

/// The shift card supplies *quantities*. No stock is assumed in the world.
/// This is a short, deterministic back-to-front lesson with an optional
/// five-step closed door, not a recipe that promises the missing items.
final class LotPlate extends ProcessPlate {
    private static final int RESET = 1, RATE = 2, NEXT = 3, STOP = 4;
    private static final int[] WHEELS = {100, 10, 1};
    private static final int EXAMPLE = 5;
    private static final String PAPER_SLOT = "veilmatics.lot_card";
    private static final String[] SLOTS = {"gate", "card", "sign"};
    private static final Component[] NUM = IntStream.rangeClosed(0, LotTicket.MAX)
            .mapToObj(i -> (Component)Component.literal(Integer.toString(i))).toArray(Component[]::new);
    private static final Track RAIL = new Track(65, 110, 131);
    private static final int INK = 0xff54331f;
    private static final int LOCK = 0xff8c432c;

    private LotTrial trial;
    private ShiftCardItem.Card bound;
    private ItemStack shown = ItemStack.EMPTY, cargo = ItemStack.EMPTY;
    private int target, onHand, shortfall, cursor = -1;
    private Component slipTarget, slipDone, slipShort, speedText, indicator, receiver, pair;
    private int speed;

    LotPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("lot.send"), text("lot.jam")), RAIL);
    }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "lot_gate", "lot.title", List.of(), List.of(
                stack(Port.LEFT, ContentRegistry.LOT_GATE_ITEM.get(), 1),
                stack(Port.REAR, ContentRegistry.SHIFT_CARD.get(), 1),
                stack(Port.RIGHT, ContentRegistry.FLAP_BOARD_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(EXAMPLE * LotTrial.INTERVAL + LotTrial.RUN_OUT),
                text("lot.input"), text("lot.count"), text("lot.rule"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < SLOTS.length; i++) {
            var slot = builder.addSlot(CRAFTING_STATION, 3 + 19 * i, 99);
            if (i == 1) slot.setSlotName(PAPER_SLOT);
            slot.addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("lot." + SLOTS[i])));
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
            return;
        }
    }

    void fromShift(ProcessPreview source, int goal, int accepted) {
        preview().report = source.report;
        preview().settingAt(0, Math.max(0, goal - accepted));
        preview().settingAt(2, goal);
        preview().settingAt(3, accepted);
        trial = null;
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

    private void readCard() {
        bound = preview().report;
        if (bound != null) {
            shown = new ItemStack(ContentRegistry.SHIFT_CARD.get());
            shown.set(ContentRegistry.SHIFT_REPORT.get(), bound);
            target = bound.at(ShiftBook.TARGET);
            onHand = 0;
            for (int i = 0; i < ShiftBook.BINS; i++) onHand += bound.at(ShiftBook.PIECES + i);
            shortfall = LotGateBlock.shortfall(bound);
            cargo = BuiltInRegistries.ITEM.getOptional(bound.product())
                    .map(i -> i.getDefaultInstance()).orElse(ItemStack.EMPTY);
        } else {
            shown = ItemStack.EMPTY;
            target = preview().setting(2, 12);
            onHand = preview().setting(3, target - EXAMPLE);
            shortfall = Math.max(0, target - onHand);
            cargo = ContentRegistry.ETCHED_CRYSTAL.get().getDefaultInstance();
        }
        slipTarget = NUM[target];
        slipDone = onHand < NUM.length ? NUM[onHand] : Component.literal(Integer.toString(onHand));
        slipShort = NUM[shortfall];
    }

    private LotTrial model() {
        boolean changed = trial == null || bound != preview().report;
        if (changed) readCard();
        int goal = !cargo.isEmpty() ? preview().setting(0, shortfall) : 0;
        int factor = preview().setting(1, 0) == 1 ? (factor(goal) == 1 ? 4 : 1) : factor(goal);
        if (changed || trial.goal() != goal || (goal > 0 && upgraded() != (trial.blockAt() >= 0)) || factor != speed) {
            trial = new LotTrial(goal, upgraded());
            cursor = -1;
            speed = factor;
            speedText = Component.literal("×" + speed);
            preview().cycleTicks(Math.ceilDiv(trial.ticks(), speed), now());
        }
        return trial;
    }

    private static int factor(int goal) {
        return goal < 12 ? 1 : goal < 40 ? 4 : goal < 120 ? 8 : goal < 400 ? 24 : 64;
    }

    @Override int keyAt(double x, double y) {
        if (x < 54 && y >= 21 && y < 95) return RESET;
        if (x >= 87 && x < 141 && y >= 22 && y < 48) return WHEELS[(int)((x - 87) / 18)] + 4;
        if (x >= 55 && x < 87 && y >= 22 && y < 50) return RATE;
        if (x >= 148 && x < 202 && y >= 23 && y < 56) return NEXT;
        if (x >= 145 && x < 202 && y >= 56 && y < 92) return STOP;
        return -1;
    }

    @Override void pressKey(int key) {
        var path = model();
        if (key == RESET) {
            preview().settingAt(0, shortfall);
        } else if (key == RATE) {
            preview().settingAt(1, (preview().setting(1, 0) + 1) & 1);
        } else if (key == NEXT) {
            if (path.goal() > 0) preview().seek(path.next(preview().frame(now()).phase()), now());
        } else if (key == STOP) {
            selectUpgrade(!upgraded());
        } else if (!cargo.isEmpty()) {
            var ticket = LotTicket.PARKED.preset(Math.max(1, path.goal()));
            preview().settingAt(0, path.goal() > 0 ? ticket.wheel(key - 4).goal() : key - 4);
        }
        model();
    }

    @Override Component displayTitle() { return text(preview().report != null ? "lot.real" : "lot.title"); }

    @Override Component inspectionLabel(double phase) {
        var path = model();
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(path.sampleTick(phase))));
    }

    @Override Component stage(double phase) {
        var path = model();
        int t = path.sampleTick(phase);
        if (path.goal() == 0) return text(cargo.isEmpty() ? "lot.blank" : "lot.met");
        if (path.blocked(t)) return text("lot.stuck");
        if (t >= path.finishAt()) return text("lot.done");
        return text(path.belt(t) < 0 ? "lot.feed" : "lot.run");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var path = model();
        double time = path.ticks() * (double)frame.phase();
        int t = path.sampleTick(frame.phase()), done = path.delivered(t);
        boolean held = path.blocked(t), over = done == path.goal(), disabled = path.goal() == 0;
        if (cursor != t) {
            cursor = t;
            indicator = stage(frame.phase());
            pair = text("lot.balance", done, path.goal() - done);
            receiver = text("lot.light", path.signal(t));
        }
        int tint = overKey(RESET) ? LOCK : INK;
        ProcessArt.text(g, text(bound == null ? "lot.sample" : "lot.signed"), 30, 31, 36, tint);
        ProcessArt.text(g, slipTarget, 29, 46, 32, tint);
        ProcessArt.text(g, slipDone, 29, 60, 29, tint);
        ProcessArt.text(g, slipShort, 29, 78, 31, 0xff6f3427);
        g.fill(12, 64, 16, 65, LOCK);
        g.fill(12, 80, 16, 81, LOCK);
        g.fill(12, 83, 16, 84, LOCK);
        if (overKey(RESET)) g.fill(13, 88, 46, 89, LOCK);

        for (int i = 0; i < 3; i++) {
            int x = 95 + 18 * i;
            boolean hot = overKey(4 + WHEELS[i]);
            if (hot) g.fill(x - 6, 28, x + 7, 42, 0xff68472c);
            ProcessArt.text(g, NUM[path.goal() / WHEELS[i] % 10], x, 31, 12,
                    hot ? GOLD : disabled ? RED : PAPER);
        }
        ProcessArt.text(g, speedText, 71, 31, 16, overKey(RATE) ? GOLD : SILVER);
        ProcessArt.text(g, NUM[done], 175, 32, 39, overKey(NEXT) ? PAPER : over ? GOLD : MINT);
        for (int n = 0; n < 15; n++) {
            int x = 153 + 3*n;
            g.fill(x, 49, x + 2, 54, n < path.signal(t) ? over ? GOLD : MINT : 0xff2e4144);
        }
        ProcessArt.text(g, receiver, 174, 62, 23, GOLD);
        ProcessArt.text(g, indicator, 175, 80, 44, held ? RED : over ? GOLD : PAPER);

        float travel = path.belt(time);
        int wheel = held || over ? 0 : (int)time % 4;
        for (int i = 0; i < 6; i++) {
            int x = 62 + 12 * i;
            g.fill(x + (wheel == 1 ? 2 : wheel == 3 ? -2 : 0), 72 + (wheel == 0 ? -2 : wheel == 2 ? 2 : 0),
                    x + 1 + (wheel == 1 ? 2 : wheel == 3 ? -2 : 0), 73 + (wheel == 0 ? -2 : wheel == 2 ? 2 : 0), GOLD);
        }
        for (int x = 58 + wheel; x < 139; x += 8) g.fill(x, 65, x + 4, 67, 0xff506e73);
        if (travel >= 0 && !cargo.isEmpty()) {
            int xx = 57 + Math.round(68 * travel);
            g.fill(xx, 64, xx + 16, 66, 0xff090f15);
            g.item(cargo, xx, 49);
        }
        int down = over || held ? 19 : Math.max(0, 18 - 3 * t);
        g.fill(139, 44, 145, 48 + down, 0xffa35d34);
        g.fill(140, 45, 142, 47 + down, 0xffffc476);
        g.fill(136, 44 + down, 147, 49 + down, held ? 0xffad3b23 : 0xffcc7536);
        g.fill(136, 44 + down, 147, 45 + down, held ? RED : GOLD);
        if (overKey(STOP)) g.fill(151, 77, 197, 79, upgraded() ? RED : MINT);
        ProcessArt.text(g, pair, 99, 86, 85, disabled ? SILVER : MINT);
        ProcessArt.text(g, disabled ? text(cargo.isEmpty() ? "lot.unknown" : "lot.skip")
                : text("lot.check", cargo.getHoverName(), path.goal()), 130, 98, 134, PAPER);

        if (path.blockAt() > 0) {
            int x = 65 + 131 * path.blockAt() / path.ticks();
            int w = Math.max(1, 131 * LotTrial.SHUT_FOR / path.ticks());
            g.fill(x, 108, x + w, 113, 0xffa0412b);
        }
        int pos = 65 + Math.round(frame.phase() * 131);
        g.fill(65, 110, pos, 111, MINT);
        g.fill(pos - 1, 107, pos + 2, 115, held ? RED : GOLD);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean jam, Ratings ignored) {
        tip.add(text(jam ? "lot.jam_detail" : "lot.free_detail"));
        tip.add(text("lot.count"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var path = model();
        int t = path.sampleTick(phase);
        tip.add(text("lot.balance", path.delivered(t), path.goal() - path.delivered(t)));
        tip.add(text("lot.comparator", path.signal(t)));
        if (path.blocked(t)) tip.add(text("lot.jam_detail"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var path = model();
        int key = keyAt(x, y);
        if (key == RESET) {
            tip.add(text("lot.paper", target, onHand, shortfall));
            tip.add(text(cargo.isEmpty() ? "lot.unknown" : "lot.restore"));
        } else if (key == RATE) {
            tip.add(text("lot.rate", speed));
            tip.add(text("lot.time", EngineeringUnits.duration(Electrical.seconds(path.finishAt()))));
        } else if (key == NEXT) {
            tip.add(text("lot.next"));
            tip.add(text("lot.comparator", path.signal(path.sampleTick(preview().frame(now()).phase()))));
        } else if (key == STOP) {
            tip.add(text("lot.door"));
            tip.add(text("lot.jam_detail"));
        } else if (key > STOP) {
            tip.add(text("lot.set"));
            tip.add(text("lot.reset"));
        } else if (x > 55 && y < 95) {
            tip.add(text("lot.gate"));
            tip.add(text("lot.rule"));
        }
    }
}
