package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import io.github.tki_sor.veilmatics.simulation.RailDispatch;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.Locale;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// Absolute wagon capacity matters here. Compare a cart of copper with
/// the same dial setting and full-sized, unstackable site cases.
final class RailPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("rail_yard_parts");
    private static final int[] BAYS = {9, 27, 54, 1};
    private static final int DEPART = 30, ARRIVE = 174, FROM = 60, TO = 144;
    private static final RailDispatch DEFAULT = new RailDispatch(RailBill.DEFAULT, 9, 40, false);
    private static final String[] FIT = {"post","cart","track","depot"};
    private RailDispatch trial = DEFAULT;
    private int lastPaid = -1, lastCount = -1, lastDelivered = -1;
    private Component paid = Component.empty(), cargo = Component.empty(), arrived = Component.empty();
    private Component setting = count(DEFAULT.order()), room = spaces(DEFAULT.slots());
    private Component duration = duration(DEFAULT), coast = coast(DEFAULT);
    private RailDispatch.Stage mark = RailDispatch.Stage.HOME;
    private Component legend = label(mark);

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "rail_yard", "rail_yard.title", List.of(),
                List.of(stack(Port.LEFT, SHUTTLE_DOCK_ITEM.get(), 2),
                        stack(Port.TOP, Items.CHEST_MINECART, 1), stack(Port.BOTTOM, Items.RAIL, 2),
                        new Stack(Port.REAR, List.of(TRANSFER_TRAY_ITEM.get(), Items.BARREL,
                                WORKS_CRATE_ITEM.get(), PALLET_RACK_ITEM.get()), 2)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, DEFAULT.joules(),
                        DEFAULT.cycle(), DEFAULT.cycle()), text("rail_yard.lesson"), text("rail_yard.launch"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++) {
            builder.addSlot(CRAFTING_STATION, 4 + i * 20, 97).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(i == FIT.length - 1
                            ? ProcessLayout.hint(text("rail_yard.fit." + FIT[i]), text("rail_yard.fit.warehouse"))
                            : ProcessLayout.hint(text("rail_yard.fit." + FIT[i])));
        }
    }

    RailPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("rail_yard.copper"), text("rail_yard.cases")), new Track(87, 113, 110));
    }

    private static Component count(int n) { return Component.literal("×" + n); }
    private static Component spaces(int n) { return text("rail_yard.slots", n); }
    private static Component label(RailDispatch.Stage stage) {
        return text("rail_yard." + stage.name().toLowerCase(Locale.ROOT));
    }
    private static String seconds(int ticks) { return EngineeringUnits.duration(Electrical.seconds(ticks)); }
    private static Component duration(RailDispatch journey) {
        return journey.returns() ? Component.literal(seconds(journey.elapsed())) : text("rail_yard.stopped");
    }
    private static Component coast(RailDispatch journey) {
        return text("rail_yard.coast", seconds(journey.cruiseTicks()));
    }
    private int dial() { return preview().setting(0, DEFAULT.dial()); }
    private int bay() { return preview().setting(1, 0); }
    private int cruise() { return preview().setting(2, DEFAULT.cruiseTicks()); }
    private RailDispatch order() {
        if (trial.dial() != dial() || trial.slots() != BAYS[bay()]
                || trial.cases() != upgraded() || trial.cruiseTicks() != cruise()) {
            trial = new RailDispatch(dial(), BAYS[bay()], cruise(), upgraded());
            setting = count(trial.order());
            room = spaces(trial.slots());
            duration = duration(trial);
            coast = coast(trial);
        }
        return trial;
    }
    private void retime() { preview().cycleTicks(order().cycle(), now()); }
    @Override void selectUpgrade(boolean alone) {
        super.selectUpgrade(alone);
        retime();
    }

    @Override int keyAt(double x, double y) {
        if (y < 31 || y >= 92) return -1;
        if (x < 50) return 0;
        return x >= 154 ? 1 : -1;
    }
    @Override void pressKey(int key) {
        if (key == 0) preview().settingAt(0, dial() % 10 + 1);
        if (key == 1) preview().settingAt(1, (bay() + 1) % BAYS.length);
        retime();
    }
    @Override boolean regulator(double x, double y) {
        return x >= 50 && x < 154 && y >= 61 && y < 92;
    }
    @Override void beginAdjust(double x, double y) { adjust(x, y); }
    @Override void adjust(double x, double y) {
        int step = Math.clamp((int) Math.round((x - FROM) / 6), 0, 14);
        if (cruise() != 10 * (step + 1)) {
            preview().settingAt(2, 10 * (step + 1));
            retime();
        }
    }

    @Override Component stage(double phase) { return label(order().sample(phase).stage()); }
    @Override Component inspectionLabel(double phase) {
        var example = order();
        return Component.literal(seconds(Math.min(example.elapsed(), (int) (example.cycle() * phase))));
    }
    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var example = order();
        var stop = example.sample(frame.phase());
        if (lastPaid != stop.joules()) {
            lastPaid = stop.joules(); paid = Component.literal(EngineeringUnits.energy(lastPaid));
        }
        if (lastCount != stop.onBoard()) {
            lastCount = stop.onBoard(); cargo = count(lastCount);
        }
        if (lastDelivered != stop.delivered()) {
            lastDelivered = stop.delivered(); arrived = count(lastDelivered);
        }
        if (mark != stop.stage()) { mark = stop.stage(); legend = label(mark); }
        boolean halt = mark == RailDispatch.Stage.OVERBILL || mark == RailDispatch.Stage.NO_ROOM;
        int tint = halt ? 0xFFFFA575 : MINT;
        int train = DEPART + (int) Math.round((ARRIVE - DEPART) * stop.travel());
        part(g, train - 10, 37, 0, 0, 21, 15);
        if (stop.onBoard() > 0 && example.cases()) part(g, train - 10, 37, 22, 0, 21, 6);
        part(g, 10, 30, 0, 16, 25, 23);
        part(g, 169, 30, 30, 16, 25, 23);
        double swing = .5 - .5 * Math.cos(Math.TAU * stop.arm());
        int lift = (int) Math.round(swing * 15);
        boolean outbound = mark == RailDispatch.Stage.LOADING;
        boolean returning = mark == RailDispatch.Stage.UNLOADING;
        hook(g, 15 + (outbound ? lift : 0), outbound && stop.arm() < .5);
        hook(g, 189 - (returning ? lift : 0), returning && stop.arm() >= .5);
        g.fill(47, 20, 157, 31, 0xE6152731);
        ProcessArt.text(g, legend, 102, 21, 106, tint);
        g.fill(1, 65, 49, 76, 0xED172731);
        g.fill(155, 65, 203, 76, 0xED172731);
        part(g, 4, 68, example.cases() ? 58 : 46, 0, 12, 6);
        ProcessArt.text(g, cargo, 31, 66, 29, GOLD);
        part(g, 158, 68, example.cases() ? 58 : 46, 0, 12, 6);
        ProcessArt.text(g, arrived, 185, 66, 29, MINT);
        g.fill(FROM - 2, 69, TO + 3, 73, INK);
        for (int i = 0; i <= 14; i++) {
            int x = FROM + 6 * i;
            g.fill(x, 69, x + 1, 72, SILVER);
        }
        int cursor = FROM + 6 * (cruise() / 10 - 1);
        g.fill(cursor - 2, 66, cursor + 3, 75, INK);
        g.fill(cursor - 1, 67, cursor + 2, 74, GOLD);
        ProcessArt.text(g, setting, 26, 80, 42, overKey(0) ? PAPER : GOLD);
        ProcessArt.text(g, coast, 102, 80, 92, PAPER);
        ProcessArt.text(g, room, 178, 80, 42, overKey(1) ? PAPER : MINT);
        ProcessArt.text(g, paid, 113, 97, 52, GOLD);
        ProcessArt.text(g, duration, 171, 97, 52, example.returns() ? MINT : 0xFFFFA575);
        int pos = 87 + Math.round(110 * frame.phase());
        g.fill(87, 113, pos + 1, 114, GOLD);
        g.fill(pos, 110, pos + 1, 117, PAPER);
    }

    private void hook(GuiGraphicsExtractor g, int x, boolean holding) {
        part(g, x - 4, 31, 70, 0, 9, 7);
        if (holding) part(g, x - 4, 35, upgraded() ? 58 : 46, 0, 12, 6);
    }
    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }
    private static void bill(ITooltipBuilder tip, RailDispatch offer) {
        tip.add(text("rail_yard.bill", offer.delivered(), offer.order(), offer.strokes(), EngineeringUnits.energy(offer.joules())));
        if (!offer.departs()) tip.add(text("rail_yard.train_limit"));
        else if (!offer.returns()) tip.add(text("rail_yard.waiting", offer.sent() - offer.delivered()));
        else tip.add(text("rail_yard.run", seconds(offer.workTicks()), seconds(offer.elapsed())));
    }
    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var frame = order().sample(phase);
        tip.add(text("rail_yard.progress", frame.onBoard(), frame.delivered(), EngineeringUnits.energy(frame.joules())));
    }
    @Override void describeMode(ITooltipBuilder tip, boolean cases, Ratings ignored) {
        var offer = new RailDispatch(dial(), BAYS[bay()], cruise(), cases);
        tip.add(text(cases ? "rail_yard.case_hint" : "rail_yard.copper_hint"));
        bill(tip, offer);
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (x < 82 && y > 93) return;
        int key = keyAt(x, y);
        if (key == 0) tip.add(text("rail_yard.order", order().order(), RailBill.target(dial() % 10 + 1)));
        else if (key == 1) tip.add(text("rail_yard.swap", order().slots(), BAYS[(bay() + 1) % BAYS.length]));
        else if (regulator(x, y)) tip.add(text("rail_yard.drag"));
        else tip.add(text("rail_yard.cost"));
        bill(tip, order());
        if (key == 1) tip.add(text("rail_yard.safe"));
        else if (key == 0) tip.add(text("rail_yard.select"));
        else tip.add(text("rail_yard.assume"));
    }
}
