package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.StackerTiming.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.server.PalletRackEntity;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// Same two loads, two different orders of operations. This is a dispatch
/// experiment, not a conversion of the orange goods into the green ones.
final class WarehousePlate extends ProcessPlate {
    private static final int START = 4, STEP_PX = 9, GROUND = 94, ORDER = 16;
    private static final int[] LOTS = {1, 4, 8, LOT};
    private static final String[] NOTES = {"drive", "rack", "belt", "source"};
    private static final Identifier PARTS = texture("warehouse_parts");
    private static final Component[] KEYS = IntStream.of(LOTS)
            .mapToObj(v -> Component.literal("×" + v)).toArray(Component[]::new);
    private static final Scrubber LOG = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= 107 && x < 201 && y >= 72 && y < 102;
        }
        @Override public double fraction(double x, double y) { return Math.clamp((x - 110) / 88, 0, 1); }
    };

    static List<MachineRecipe> recipes() {
        int period = roundTripTicks(START);
        return List.of(card(Machine.WAREHOUSING, "backhaul", "rack.title", List.of(),
                List.of(stack(Port.BOTTOM, STACKER_ITEM.get(), 1), stack(Port.TOP, PALLET_RACK_ITEM.get(), 1),
                        stack(Port.FRONT, BELT_ITEM.get(), 2),
                        new Stack(Port.REAR, List.of(POWER_CABLE_ITEM.get(), SHAFT_ITEM.get()), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN,
                        2 * roundTripJ(START), 2 * period, period),
                text("rack.lesson"), text("rack.pairing")), CranePlate.recipe(), WinchPlate.recipe(), StowagePlate.recipe(),
                PickerPlate.recipe(), JigPlate.recipe(), PairedDiePlate.recipe(), OutfeedPlate.recipe(), FollowerPlate.recipe(), OrderRackPlate.recipe(),
                BandingPlate.recipe(), PrismPlate.recipe(),
                RopePlate.recipe(), LoaderPlate.recipe(), RailPlate.recipe(), RailJunctionPlate.recipe(), SidingPlate.recipe(), TwinArmPlate.recipe(), DeparturePlate.recipe(), WeighPlate.recipe(), SpurPlate.recipe(),
                FreightPlate.recipe(), SampleRoutePlate.recipe(), SampleBankPlate.recipe(), SampleRailPlate.recipe(), SampleSorterPlate.recipe(),
                RestockPlate.recipe(), CasingPlate.recipe(), LiftRelayPlate.recipe(),
                DistrictPlate.recipe(), BulkTerracePlate.recipe());
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < NOTES.length; i++)
            builder.addSlot(CRAFTING_STATION, 109 + i * 23, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("rack.fit." + NOTES[i])));
    }

    WarehousePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("rack.split"), text("rack.together")), LOG);
    }

    private int floors() { return preview().setting(0, START); }
    private int lotKey() { return preview().setting(1, 2); }
    private int trips() { return upgraded() ? 1 : 2; }
    private int ticks() { return trips() * roundTripTicks(floors()); }

    @Override void selectUpgrade(boolean paired) {
        super.selectUpgrade(paired);
        preview().cycleTicks(ticks(), now());
    }

    @Override int keyAt(double x, double y) {
        if (x >= 3 && x < 58 && y >= GROUND - FLOORS * STEP_PX && y < GROUND)
            return 1 + (GROUND - 1 - (int) y) / STEP_PX;
        if (x >= 108 && x < 200 && y >= 104 && y < 119) return ORDER + ((int) x - 108) / 23;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key >= 1 && key <= FLOORS) {
            preview().settingAt(0, key);
            preview().cycleTicks(ticks(), now());
        } else if (key >= ORDER && key < ORDER + LOTS.length) {
            preview().settingAt(1, key - ORDER);
        }
    }

    private int leg(double phase) { return Math.min(2 * trips() - 1, (int) (phase * 2 * trips())); }
    private int payload(int leg) { return leg == 0 ? 1 : leg == 2 * trips() - 1 ? 2 : 0; }
    private int tint(int leg) {
        return switch (payload(leg)) { case 1 -> GOLD; case 2 -> MINT; default -> 0xFF6A8287; };
    }
    @Override Component stage(double phase) {
        int leg = leg(phase);
        return text("rack." + switch (payload(leg)) {
            case 1 -> "store";
            case 2 -> "dispatch";
            default -> leg == 1 ? "lower" : "raise";
        });
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int floors = floors(), leg = leg(frame.phase()), cargo = payload(leg);
        float units = (frame.phase() * 2 * trips() - leg) * floors;
        float distance = (int) units + travel(units - (int) units);
        int rise = Math.round(((leg & 1) == 0 ? distance : floors - distance) * STEP_PX);
        int y = GROUND - rise;
        for (int i = 1; i <= FLOORS; i++) {
            int level = GROUND - STEP_PX * i;
            int row = i == floors ? 2 : i <= floors ? 1 : 0;
            part(g, 3, level, 0, row * 10, 55, STEP_PX);
            part(g, 8, level + 3, i * 4, 31, 3, 5);
            if (i == floors) {
                // The last open bin is filled on the first ascent, never removed
                // again; the return order comes from a different, pre-stocked bin.
                if (leg > 0) part(g, 43, level + 3, 16, 13, 11, 6);
                if (cargo == 2) g.fill(31, level + 3, 42, level + 9, INK);
            }
            if (overKey(i)) {
                g.fill(3, level, 58, level + 9, 0x35FFE5BE);
                g.fill(3, level, 5, level + 9, PAPER);
            }
        }

        // Cable and counterweight travel in opposite directions; the cab
        // changes its load only at an actual stop, not half-way up the shaft.
        if (y > 23) g.fill(74, 23, 75, y, SILVER);
        part(g, 91, 22 + rise, 90, 0, 7, 9);
        int beltTick = frame.sprite(1, ticks());
        Transmission.belt(g, 4, 102, 51, beltTick, false);
        part(g, 58, y, 58, cargo * 10, 29, 9);
        if (rise < 4 || floors * STEP_PX - rise < 4) part(g, 51, y + 5, 100, cargo * 3, 12, 2);
        if (cargo == 2) {
            int n = LOTS[lotKey()];
            g.fill(64, y - 2, 64 + n, y - 1, MINT);
        }

        Readings read = Readings.of(floors, trips());
        ProcessArt.text(g, read.floor, 128, 47, 24, GOLD);
        ProcessArt.text(g, read.capacity, 177, 47, 43, PAPER);
        ProcessArt.text(g, read.time, 133, 61, 34, PAPER);
        ProcessArt.text(g, read.energy, 181, 61, 39, GOLD);
        plot(g, frame.phase());
        for (int i = 0; i < LOTS.length; i++) {
            int x = 108 + 23 * i;
            boolean selected = i == lotKey(), hover = overKey(ORDER + i);
            if (selected || hover) part(g, x, 104, selected ? 24 : 0, 39, 22, 15);
            ProcessArt.text(g, KEYS[i], x + 11, 107 + (selected ? 1 : 0), 19,
                    selected ? PAPER : hover ? GOLD : SILVER);
        }
    }

    private record Readings(Component floor, Component capacity, Component time, Component energy) {
        private static final List<Readings> METER = IntStream.range(0, FLOORS * 2)
                .mapToObj(i -> new Readings(i % FLOORS + 1, 1 + i / FLOORS)).toList();
        private Readings(int tiers, int trips) {
            this(Component.literal(tiers + "F"), text("rack.slots", tiers * PalletRackEntity.SLOTS),
                    Component.literal(EngineeringUnits.duration(Electrical.seconds(roundTripTicks(tiers) * trips))),
                    Component.literal(EngineeringUnits.energy(roundTripJ(tiers) * trips)));
        }
        static Readings of(int floors, int trips) { return METER.get(floors - 1 + (trips - 1) * FLOORS); }
    }

    private void plot(GuiGraphicsExtractor g, float phase) {
        int legs = trips() * 2;
        int steps = legs * floors();
        int previous = 96, x = 110;
        for (int i = 0; i < steps; i++) {
            int leg = i / floors(), step = i % floors() + 1;
            int elevation = leg % 2 == 0 ? step : floors() - step;
            int next = 96 - (elevation * 20 + 4) / FLOORS;
            int end = 110 + (i + 1) * 88 / steps;
            int color = tint(leg);
            int pivot = (x + end) / 2;
            g.fill(x, previous, pivot, previous + 1, color);
            g.fill(pivot, Math.min(previous, next), pivot + 1, Math.max(previous, next) + 1, color);
            g.fill(pivot + 1, next, end + 1, next + 1, color);
            x = end;
            previous = next;
        }
        int marker = 110 + Math.round(88 * phase);
        g.fill(marker, 74, marker + 1, 99, 0xD9F5E6C2);
        g.fill(marker - 1, 74, marker + 2, 76, PAPER);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 64);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean paired, Ratings readings) {
        var read = Readings.of(floors(), paired ? 1 : 2);
        tip.add(text("rack.cost", read.time, read.energy));
        tip.add(text(paired ? "rack.pairing" : "rack.twice"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int k = keyAt(x, y);
        if (k >= 1 && k <= FLOORS) {
            var read = Readings.of(k, trips());
            tip.add(text("rack.mount", read.floor, read.capacity));
            tip.add(text("rack.cost", read.time, read.energy));
            tip.add(text("rack.mount_hint"));
        } else if (k >= ORDER) {
            tip.add(text("rack.order", LOTS[k - ORDER]));
            tip.add(text("rack.sample"));
            tip.add(text("rack.single_slot"));
        } else if (x < 102) {
            tip.add(text("rack.fork"));
            tip.add(text("rack.drive", EngineeringUnits.energy(STEP_J),
                    EngineeringUnits.duration(Electrical.seconds(STEP_TICKS))));
        } else if (y >= 44 && y < 58) {
            tip.add(text("rack.tier", FLOORS, PalletRackEntity.SLOTS));
            tip.add(text("rack.mount_hint"));
        } else if (y >= 58 && y < 72) {
            tip.add(text("rack.grid", EngineeringUnits.power(Electrical.watts(STEP_J, STEP_TICKS))));
            tip.add(text("rack.saved", Readings.of(floors(), 1).energy));
            tip.add(text("rack.excludes"));
        }
    }
}
