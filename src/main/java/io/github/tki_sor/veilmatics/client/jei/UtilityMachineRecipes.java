package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.waterInput;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Liquid;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.jei.ProcessStats.Power;
import io.github.tki_sor.veilmatics.simulation.BeltTrial;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock.Feed;
import io.github.tki_sor.veilmatics.simulation.MineCycle;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.CanopyTrial;
import io.github.tki_sor.veilmatics.simulation.RainDeck;
import io.github.tki_sor.veilmatics.simulation.SaddleTrial;
import io.github.tki_sor.veilmatics.simulation.RunnerTrial;
import io.github.tki_sor.veilmatics.simulation.WeirTrial;
import io.github.tki_sor.veilmatics.simulation.TankLinkTrial;
import io.github.tki_sor.veilmatics.simulation.MistTrial;
import java.util.List;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

/// Derived from the same timing tables as live equipment and the planning desk.
/// The sample volumes, fixtures and retained tools are not consumable item recipes.
final class UtilityMachineRecipes {
    private UtilityMachineRecipes() {}

    private static ProcessStats generator(int joules, int watts) {
        return new ProcessStats(Power.GRID_OUT, joules, joules * Electrical.TICKS_PER_SECOND / watts, 0);
    }

    private static Stack pipe() { return stack(FRONT, ContentRegistry.FLUID_PIPE_ITEM.get(), 1); }
    private static Stack tank() { return stack(RIGHT, ContentRegistry.SURGE_TANK_ITEM.get(), 1); }

    static List<MachineRecipe> pumping() {
        var drivers = List.of(stack(LEFT, ContentRegistry.WATER_WHEEL_ITEM.get(), 1),
                stack(RIGHT, ContentRegistry.POWER_CABLE_ITEM.get(), 1));
        var drive = new ProcessStats(Power.FLOW, ProcessWater.PUMP_MB, ProcessWater.PUMP_TICKS, 0);
        var outlet = new Liquid(RecipeIngredientRole.OUTPUT, Fluids.WATER, ProcessWater.PUMP_MB);
        return List.of(
                MillwheelPlate.recipe(false),MillwheelPlate.recipe(true),TerracedGatePlate.recipe(),RinseTrainPlate.recipe(1),RinseTrainPlate.recipe(2),
                CoastalPlate.recipe(1), CoastalPlate.recipe(2),
                WellSectionPlate.sheet(false),WellSectionPlate.sheet(true),AtmospherePlate.recipe(false),AtmospherePlate.recipe(true),
                card(Machine.PUMPING, "pipe_water", "pump.pipe", List.of(),
                        List.of(drivers.getFirst(), drivers.getLast(), pipe()), List.of(), drive,
                        List.of(outlet), text("pump.source"), text("pump.drive")),
                card(Machine.PUMPING, "fill_bucket", "pump.fill", List.of(stack(REAR, Items.BUCKET, 1)),
                        drivers, List.of(stack(FRONT, Items.WATER_BUCKET, 1)), drive,
                        text("pump.source"), text("pump.bins")),
                card(Machine.PUMPING, "surge_buffer", "surge.title", List.of(), List.of(tank(), pipe()),
                        List.of(), ProcessStats.unpowered(12 * ProcessWater.EMERGENCY_TICKS),
                        text("surge.rule"), text("surge.lock")),
                card(Machine.PUMPING, "rain_catchment", "rain.title", List.of(), List.of(
                        stack(REAR, ContentRegistry.RAIN_CROWN_ITEM.get(), 1),
                        stack(FRONT, ContentRegistry.RAIN_TROUGH_ITEM.get(), RainDeck.AREA - 1), tank(),
                        stack(LEFT, ContentRegistry.RISER_GLASS_ITEM.get(), 1)), List.of(),
                        ProcessStats.unpowered(CanopyTrial.TICKS),
                        List.of(new Liquid(RecipeIngredientRole.OUTPUT, Fluids.WATER, RainDeck.AREA * RainDeck.RAIN_MB)),
                        text("rain.rule"), text("rain.cover")),
                card(Machine.PUMPING, "equalize", "equalize.title", List.of(), List.of(
                        stack(REAR, ContentRegistry.SURGE_TANK_ITEM.get(), 2),
                        stack(LEFT, ContentRegistry.RISER_GLASS_ITEM.get(), 2),
                        stack(FRONT, ContentRegistry.FLUID_PIPE_ITEM.get(), 5),
                        stack(TOP, ContentRegistry.EQUALIZING_VALVE_ITEM.get(), 1)), List.of(),
                        ProcessStats.unpowered(TankLinkTrial.LENGTH), text("equalize.setup"), text("equalize.rule")),
                card(Machine.PUMPING, "spill_weir", "weir.title", List.of(), List.of(tank(),
                        stack(LEFT, ContentRegistry.SPILL_WEIR_ITEM.get(), 1),
                        stack(FRONT, ContentRegistry.ELECTROLYSIS_CELL_ITEM.get(), 2)), List.of(),
                        ProcessStats.unpowered(WeirTrial.PERIOD), text("weir.rule"), text("weir.setup")),
                card(Machine.PUMPING, "head_runner", "runner.title", List.of(), List.of(tank(),
                        stack(LEFT, ContentRegistry.HEAD_RUNNER_ITEM.get(), 1),
                        stack(FRONT, ContentRegistry.ELECTROLYSIS_CELL_ITEM.get(), 2)), List.of(),
                        ProcessStats.unpowered(RunnerTrial.PERIOD), text("runner.price"), text("runner.load")),
                card(Machine.PUMPING, "saddle", "arch.title", List.of(), List.of(tank(), pipe(),
                        stack(LEFT, ContentRegistry.SADDLE_PIPE_ITEM.get(), 1)), List.of(),
                        ProcessStats.unpowered(SaddleTrial.TICKS),
                        text("arch.rule"), text("arch.relative")));
    }

    static List<MachineRecipe> infusion() {
        var plate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.MOON_STEEL.get();
        var cell = ContentRegistry.MOON_CELL.get();
        var fullCell = ContentRegistry.CHARGED_MOON_CELL.get();
        var drive = stack(TOP, ContentRegistry.MOON_DRIVE.get(), 1);
        int capacity = MoonCycle.CAPACITY;
        return List.of(
                card(Machine.INFUSION, "moonlight_steel", "infusion.moonlight_steel",
                        List.of(stack(REAR, plate, 1)), List.of(drive), List.of(stack(FRONT, steel, 1)),
                        new ProcessStats(Power.MOON, 1, MoonCycle.steelTicks(false), MoonCycle.steelTicks(true)),
                        text("infusion.night"), text("infusion.steel_charge")),
                card(Machine.INFUSION, "cell_steel", "infusion.cell_steel",
                        List.of(stack(REAR, plate, capacity), stack(LEFT, fullCell, 1)), List.of(drive),
                        List.of(stack(FRONT, steel, capacity), stack(RIGHT, cell, 1)),
                        new ProcessStats(Power.MOON, capacity, MoonCycle.steelPerCellTicks(false),
                                MoonCycle.steelPerCellTicks(true)),
                        text("infusion.cell_yield", capacity), text("infusion.cell_ports")),
                card(Machine.INFUSION, "moonlight_cell", "infusion.moonlight_cell",
                        List.of(stack(REAR, cell, 1)), List.of(), List.of(stack(FRONT, fullCell, 1)),
                        new ProcessStats(Power.MOON, capacity, MoonCycle.cellChargeTicks(), 0),
                        text("infusion.night"), text("infusion.charge_cell", capacity))
        );
    }

    static List<MachineRecipe> resonance() {
        var cell = ContentRegistry.MOON_CELL.get();
        var fullCell = ContentRegistry.CHARGED_MOON_CELL.get();
        var etched = ContentRegistry.ETCHED_CRYSTAL.get();
        return List.of(
                card(Machine.RESONANCE, "water_cell", "resonance.water",
                        List.of(stack(REAR, cell, 1)), List.of(stack(LEFT, ContentRegistry.WATER_WHEEL_ITEM.get(), 1)),
                        List.of(stack(FRONT, fullCell, 1)),
                        new ProcessStats(Power.WHEEL, MoonCycle.RESONANCE_STEPS, MoonCycle.resonanceTicks(false), 0),
                        text("resonance.water_drive", MoonCycle.RESONANCE_STEPS)),
                card(Machine.RESONANCE, "tuned_cell", "resonance.tuned",
                        List.of(stack(REAR, cell, 1)), List.of(stack(TOP, etched, 1)),
                        List.of(stack(FRONT, fullCell, 1)),
                        new ProcessStats(Power.GRID_IN, MoonCycle.resonanceJ(), MoonCycle.resonanceTicks(true), 0),
                        text("resonance.tuned_drive", MoonCycle.RESONANCE_STEPS)),
                card(Machine.RESONANCE, "surplus_cell", "resonance.surplus",
                        List.of(stack(REAR, cell, 1)), List.of(stack(LEFT, ContentRegistry.SURPLUS_COIL_ITEM.get(), 1)),
                        List.of(stack(FRONT, fullCell, 1)),
                        new ProcessStats(Power.GRID_IN, MoonCycle.resonanceJ(), MoonCycle.resonanceTicks(true), 0),
                        text("surplus.seat"), text("surplus.priority"))
        );
    }

    static List<MachineRecipe> cellPower() {
        var empty = ContentRegistry.MOON_CELL.get();
        var charged = ContentRegistry.CHARGED_MOON_CELL.get();
        return List.of(card(Machine.CELL_POWER, "discharge_cell", "cell_power.discharge",
                List.of(stack(REAR, charged, 1)), List.of(), List.of(stack(TOP, empty, 1)),
                generator(Electrical.CELL_BATCH_J, Electrical.CELL_W), text("cell_power.return")));
    }

    static List<MachineRecipe> steamPower() {
        var crystal = stack(TOP, ContentRegistry.ETCHED_CRYSTAL.get(), 1);
        var duty = generator(Electrical.STEAM_BATCH_J, Electrical.STEAM_W);
        return List.of(
                card(Machine.STEAM_POWER, "boil_bucket", "steam.boil",
                        List.of(new Stack(TOP, List.of(Items.COAL, Items.CHARCOAL), 1)),
                        List.of(crystal), List.of(), duty, List.of(waterInput(ProcessWater.STEAM_MB)),
                        text("steam.on_demand"), text("steam.loop")),
                card(Machine.STEAM_POWER, "surge_cooling", "cooling.title",
                        List.of(), List.of(tank(), crystal), List.of(),
                        ProcessStats.unpowered(duty.ticks() * 4), text("cooling.direct"), text("cooling.air")),
                card(Machine.STEAM_POWER, "wet_tower", "mist.title", List.of(),
                        List.of(tank(), stack(LEFT, ContentRegistry.WET_TOWER_ITEM.get(), 1)), List.of(),
                        ProcessStats.unpowered(MistTrial.TICKS), text("mist.rule"), text("mist.lesson")),
                card(Machine.STEAM_POWER, "heat_bank", "recover.title", List.of(), List.of(
                        stack(REAR, ContentRegistry.STEAM_GENERATOR_ITEM.get(), 1), crystal, tank(),
                        stack(LEFT, ContentRegistry.RECUPERATOR_ITEM.get(), 1),
                        stack(FRONT, ContentRegistry.ALLOY_FURNACE_ITEM.get(), 1)), List.of(),
                        ProcessStats.unpowered(io.github.tki_sor.veilmatics.simulation.RecoveryTrial.TICKS),
                        text("recover.guide"), text("recover.script")),
                DynamoPlate.recipe(false), DynamoPlate.recipe(true), DynamoPlate.contactor(), AlternatorPlate.card(), ImpulsePlate.card(), DrumPlate.card(), ExhaustPlate.card(), TurbinePlate.card(),
                EngineHallPlate.recipe(false),EngineHallPlate.recipe(true),
                SteamTrainPlate.cardFor(io.github.tki_sor.veilmatics.server.SteamTrainDrawings.Arrangement.STARTER),
                SteamTrainPlate.cardFor(io.github.tki_sor.veilmatics.server.SteamTrainDrawings.Arrangement.FLOOR),
                SteamTrainPlate.cardFor(io.github.tki_sor.veilmatics.server.SteamTrainDrawings.Arrangement.TOWER),
                SteamTrainPlate.cardFor(io.github.tki_sor.veilmatics.server.SteamTrainDrawings.Arrangement.OFFSET));
    }

    static List<MachineRecipe> condensing() {
        return List.of(
                card(Machine.CONDENSING, "cobblestone", "condense.form", List.of(), List.of(),
                        List.of(stack(FRONT, Items.COBBLESTONE, 4)),
                        new ProcessStats(Power.GRID_IN, Electrical.STORAGE_STEP_J,
                                Electrical.STORAGE_STEP_J * Electrical.TICKS_PER_SECOND / Electrical.ROCK_W, 0),
                        List.of(waterInput(ProcessWater.QUENCH_MB)), text("condense.options"), text("condense.hot")),
                card(Machine.CONDENSING, "prime_lines", "primer.title", List.of(), List.of(pipe()), List.of(),
                        ProcessStats.unpowered(PrimerPlate.PREVIEW_TICKS), text("primer.rule"), text("primer.timing")));
    }

    static List<MachineRecipe> mining() {
        return List.of(mine(true, false), mine(false, false), mine(true, true), mine(false, true),
                HoistPlate.recipe(false), HoistPlate.recipe(true),
                BrinePlate.recipe(false), BrinePlate.recipe(true),
                CrusherPlate.recipe(Feed.IRON), CrusherPlate.recipe(Feed.COPPER),
                CrusherPlate.recipe(Feed.STONE), CrusherPlate.recipe(Feed.GRAVEL),
                MagnetPlate.recipe(),
                WashFloorPlate.screen(true,false),WashFloorPlate.screen(false,false),WashFloorPlate.screen(true,true),
                WashFloorPlate.screen(false,true),WashFloorPlate.magnetic(),WashFloorPlate.cascade(),
                RifflePlate.recipe(true, false), RifflePlate.recipe(false, false),
                RifflePlate.recipe(true, true), RifflePlate.recipe(false, true),
                SluicePocketPlate.recipe(true), SluicePocketPlate.recipe(false),
                FormingPlate.recipe(true), FormingPlate.recipe(false),
                SwagePlate.recipe(true), SwagePlate.recipe(false), SurveyPlate.card(), LodePlate.card(),
                FinesPlate.district("calcite",5696,0),FinesPlate.district("quartz",6720,64),FinesPlate.district("redstone",4544,192));
    }

    private static MachineRecipe mine(boolean iron, boolean sorted) {
        String id = (sorted ? "sort_" : "raw_") + (iron ? "iron" : "copper");
        var fixture = stack(BOTTOM, ContentRegistry.SHAFT_ITEM.get(), MineCycle.SHAFT_COUNT);
        var kept = sorted ? List.of(fixture, stack(TOP, ContentRegistry.ARCANE_CHIP.get(), 1)) : List.of(fixture);
        var out = sorted ? List.of(
                stack(FRONT, iron ? Items.IRON_NUGGET : Items.COPPER_NUGGET, MineCycle.MAIN_NUGGETS),
                stack(TOP, iron ? Items.COPPER_NUGGET : Items.IRON_NUGGET, MineCycle.SECONDARY_NUGGETS))
                : List.of(stack(FRONT, iron ? Items.RAW_IRON : Items.RAW_COPPER, 1));
        return card(Machine.MINING, id, "mine." + id, List.of(), kept, out,
                new ProcessStats(Power.GRID_IN, MineCycle.ENERGY_J, MineCycle.TICKS, 0),
                text("mine.floor"), text(sorted ? "mine.separate" : "mine.depth"));
    }

    static List<MachineRecipe> conveying() {
        return List.of(card(Machine.CONVEYING, "belt_line", "belt.title", List.of(),
                List.of(stack(BOTTOM, ContentRegistry.BELT_ITEM.get(), BeltTrial.LENGTH),
                        stack(TOP, ContentRegistry.MOON_DRIVE.get(), BeltTrial.LENGTH)),
                List.of(), new ProcessStats(Power.NONE, 0, BeltTrial.ticks(false), BeltTrial.ticks(true)),
                text("belt.scenario")),BucketCircuitPlate.recipe(4),BucketCircuitPlate.recipe(7));
    }

    static List<MachineRecipe> lavaBucketing() {
        return List.of(card(Machine.LAVA_BUCKETING, "fill_bucket", "lava.fill",
                List.of(stack(REAR, Items.BUCKET, 1)), List.of(), List.of(stack(FRONT, Items.LAVA_BUCKET, 1)),
                ProcessStats.unpowered(Electrical.TICKS_PER_SECOND),
                List.of(new Liquid(RecipeIngredientRole.INPUT, Fluids.LAVA, ProcessWater.BUCKET_MB)),
                text("lava.select"), text("lava.cauldron"), text("lava.barrels")));
    }
}
