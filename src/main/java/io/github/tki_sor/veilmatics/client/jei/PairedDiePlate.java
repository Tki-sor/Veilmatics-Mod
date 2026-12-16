package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.TrayRun;
import java.util.List;
import java.util.Locale;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// The gorge starts with a slow press. Installing the second table alone
/// does not speed that press up. The operator can reroute each inlet and
/// compare one and two workstations without touching a real inventory.
final class PairedDiePlate extends ProcessPlate {
    private static final int PLATES = 0, COPPER = 1, CELLS = 2, OUTLET = 3, FOLLOW = 4, ARM_LESSON = 5;
    private static final String[] STATIONS = {"arm", "bed", "die"};
    private static final String[] MATERIALS = {"ingots", "sheets", "shaft"};
    private static final int[] KEYS = {4, 71, 133}, WIDTH = {65, 60, 67};
    private static final Component STEP = Component.literal(EngineeringUnits.energy(AssemblyClock.BATCH_J / 2));
    private static final Component BOTH = Component.literal(EngineeringUnits.energy(AssemblyClock.BATCH_J));
    private static final Component OFF = Component.literal("—");

    private static Component label(String key, Object... data) {
        return MachineRecipe.text("tray_run." + key, data);
    }

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "paired_die", "tray_run.title",
                List.of(stack(Port.TOP, Items.COPPER_INGOT, 2), stack(Port.LEFT, IRON_PLATE.get(), 2),
                        stack(Port.BOTTOM, SHAFT_ITEM.get(), 1)),
                List.of(stack(Port.LEFT, PICKER_ARM_ITEM.get(), 1), stack(Port.REAR, LOCATOR_TABLE_ITEM.get(), 1),
                        stack(Port.FRONT, JIG_TABLE_ITEM.get(), 1)),
                List.of(stack(Port.RIGHT, TRANSFER_TRAY_ITEM.get(), TrayRun.BATCH)),
                new ProcessStats(ProcessStats.Power.GRID_IN, AssemblyClock.BATCH_J, AssemblyClock.cycleTicks(true), 0),
                label("lesson"), label("assume"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int k = 0; k < MATERIALS.length; k++)
            builder.addSlot(INPUT, 5, 23 + k * 24).addItemStacks(recipe.inputs().get(k).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label(MATERIALS[k])));
        for (int k = 0; k < STATIONS.length; k++)
            builder.addSlot(CRAFTING_STATION, 45 + k * 39, 23).addItemStacks(recipe.kept().get(k).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(label(STATIONS[k])));
        builder.addSlot(OUTPUT, 181, 47).addItemStacks(recipe.outputs().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(label("use")));
    }

    PairedDiePlate(MachineRecipe recipe) {
        super(recipe, null, new Track(8, 116, 188));
        preview().cycleTicks(run().periodTicks(), now());
    }

    TrayRun run() {
        var p = preview();
        return TrayRun.of(p.setting(PLATES, 0), p.setting(COPPER, 0) > 0, p.setting(CELLS, 1) > 0, p.setting(OUTLET, 0));
    }

    @Override int keyAt(double x, double y) {
        // The selector sits below the genuine JEI result, never over its slot.
        if (x >= 26 && x < 73 && y >= 44 && y < 69 && run().usesArm()) return ARM_LESSON;
        if (x >= 154 && x < 201 && y >= 70 && y < 89) return OUTLET;
        if (x >= 146 && x < 180 && y >= 42 && y < 68 && run().outlet() == TrayRun.Outlet.SPLIT) return FOLLOW;
        if (y >= 92 && y < 110) for (int i = 0; i < KEYS.length; i++)
            if (x >= KEYS[i] && x < KEYS[i] + WIDTH[i]) return i;
        return -1;
    }

    @Override void pressKey(int key) {
        var row = run();
        var p = preview();
        switch (key) {
            case PLATES -> p.settingAt(key, TrayRun.of(row.source().ordinal() + 1, false, true).source().ordinal());
            case COPPER -> p.settingAt(key, row.fastCopper() ? 0 : 1);
            case CELLS -> p.settingAt(key, row.paired() ? 0 : 1);
            case OUTLET -> p.settingAt(key, row.nextOutlet());
            case ARM_LESSON -> {
                MachineBook.open(Machine.WAREHOUSING.recipeId("swing_picker"), page -> page.selectUpgrade(row.rotary()));
                return;
            }
            case FOLLOW -> {
                MachineBook.open(Machine.WAREHOUSING.recipeId("outfeed"));
                return;
            }
            default -> { return; }
        }
        // A paused comparison keeps the same position and pause state.
        p.cycleTicks(run().periodTicks(), now());
    }

    private record Dial(TrayRun line, Component cause, Component title, Component iron, Component copper,
                        Component stations, Component rate, Component period) {
        static Dial read(TrayRun r) {
            var limit = label("limit." + r.bottleneck().name().toLowerCase(Locale.ROOT));
            return new Dial(r, limit, label("now", limit),
                    label("feed." + r.source().name().toLowerCase(Locale.ROOT), r.plates()),
                    label("copper", r.copper()), label(r.paired() ? "pair" : "solo", r.capacity()),
                    Component.literal("≤" + EngineeringUnits.perMinute(r.trays())),
                    Component.literal(EngineeringUnits.duration(Electrical.seconds(r.periodTicks()))));
        }
    }

    private Dial cached;

    private Dial dial() {
        var line = run();
        if (cached == null || cached.line() != line) cached = Dial.read(line);
        return cached;
    }

    @Override Component displayTitle() { return dial().title(); }

    @Override Component stage(double phase) {
        var row = dial();
        var tool = row.line().flight(phase);
        if (tool.stamping()) return label(tool.aligning() ? "overlap" : "pressing");
        return tool.aligning() ? label(row.line().paired() ? "align" : "pre") : row.cause();
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var r = run();
        switch (keyAt(x, y)) {
            case PLATES -> {
                tip.add(label("in." + r.source().name().toLowerCase(Locale.ROOT)));
                tip.add(label("next"));
            }
            case COPPER -> {
                tip.add(label("in.copper", r.copper()));
                tip.add(label("toggle"));
            }
            case CELLS -> {
                tip.add(label("compare", r.capacity()));
                tip.add(label("toggle.cell"));
            }
            case OUTLET -> {
                tip.add(label(switch (r.outlet()) {
                    case STORAGE -> "to.store";
                    case BELT -> "to.belt";
                    case SPLIT -> "to.split";
                }));
                if (r.toBelt()) {
                    int gate = AssemblyClock.dispatchTicks(r.paired(), TrayRun.BATCH, true);
                    tip.add(label("spacing", EngineeringUnits.duration(Electrical.seconds(AssemblyClock.STEP_TICKS)),
                            60 * Electrical.TICKS_PER_SECOND * TrayRun.BATCH / gate));
                }
                if (r.outlet() == TrayRun.Outlet.SPLIT) tip.add(label("see.split"));
                tip.add(label("switch.out"));
            }
            case ARM_LESSON -> {
                tip.add(label(r.rotary() ? "grip_twin" : "grip"));
                tip.add(label("see.arm"));
            }
            case FOLLOW -> {
                tip.add(label("to.split"));
                tip.add(label("see.split"));
            }
            default -> {
                if (x < 74 && y < 90) {
                    tip.add(label("demand", r.trays(), r.trays(), EngineeringUnits.number(r.trays() / 2.0)));
                    tip.add(label("assume"));
                } else if (x < 155) {
                    tip.add(label("draw", EngineeringUnits.power(r.connectedW()), EngineeringUnits.power(r.meanW())));
                    tip.add(label("cost", EngineeringUnits.energy(r.joules())));
                    tip.add(label(!r.usesArm() ? "bypass" : r.rotary() ? "grip_twin" : "grip"));
                } else {
                    tip.add(label("yield", r.trays(), r.capacity()));
                    tip.add(label("warm", dial().period()));
                }
            }
        }
    }

    private void key(GuiGraphicsExtractor g, int i, Component value, boolean limit) {
        int x = KEYS[i], w = WIDTH[i];
        if (overKey(i)) g.fill(x + 1, 94, x + w - 1, 107, 0xFF355253);
        if (limit) g.fill(x + 3, 107, x + w - 3, 108, GOLD);
        text(g, value, x + 4 + w / 2, 97, w - 13, limit ? GOLD : overKey(i) ? PAPER : SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var view = dial();
        var r = view.line();
        TrayCutaway.draw(g, r, frame.phase());
        text(g, view.rate(), 177, 27, 47, MINT);
        boolean slide = r.bottleneck() == TrayRun.Limit.SLIDE;
        if (overKey(OUTLET)) g.fill(154, 70, 201, 89, 0xFF355253);
        TrayCutaway.destination(g, r.outlet(), slide ? GOLD : overKey(OUTLET) ? PAPER : MINT);
        if (overKey(ARM_LESSON)) g.fill(28, 68, 72, 69, PAPER);
        if (overKey(FOLLOW)) g.fill(146, 66, 179, 67, PAPER);
        text(g, view.period(), 184, 76, 30, slide ? GOLD : PAPER);
        text(g, r.paired() ? STEP : OFF, 94, 77, 29, r.paired() ? SILVER : 0xFF6F828A);
        text(g, r.paired() ? STEP : BOTH, 134, 77, 31, SILVER);
        var why = r.bottleneck();
        key(g, PLATES, view.iron(), why == TrayRun.Limit.PRESS || why == TrayRun.Limit.PICKER);
        key(g, COPPER, view.copper(), why == TrayRun.Limit.COPPER);
        key(g, CELLS, view.stations(), why == TrayRun.Limit.SINGLE || why == TrayRun.Limit.PAIR);
        int cursor = 8 + Math.round(188 * frame.phase());
        if (cursor > 8) g.fill(8, 115, cursor, 117, MINT);
        g.fill(cursor - 1, 112, cursor + 2, 119, PAPER);
    }
}
