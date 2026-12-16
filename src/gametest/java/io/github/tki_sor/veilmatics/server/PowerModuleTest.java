package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PowerModuleTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "power_module");
    private static final Identifier SOLAR = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "power_module_solar");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final PowerModules GRID = new PowerModules();
    private PowerModuleTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(TEST, PowerModuleTest::check);
            registry.register(SOLAR, PowerModuleTest::storeSolarSteam);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 40, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
        event.registerTest(SOLAR, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, SOLAR),
                new TestData<>(event.registerEnvironment(SOLAR), TEMPLATE, 60, 0, true)));
    }

    private record Draft(Map<BlockPos, BlockState> shells, Map<BlockPos, MachinePorts> ports) implements ModuleRule.Draft {
        @Override public BlockState planned(BlockPos p) { return shells.get(p); }
        @Override public MachinePorts plannedPorts(BlockPos p) { return ports.get(p); }
    }

    /// A valley shop can be commissioned before the rain canopy or mirrors
    /// are finished. Use a known thermal reserve to isolate cabling from sky,
    /// time of day, weather, and the pressure in a neighbour's water tower.
    private static void storeSolarSteam(GameTestHelper test) {
        var level = test.getLevel();
        var unit = new BlockPos(5, 3, 1);
        var well = unit.south(9);
        test.setBlock(unit, POWER_ACCUMULATOR.get());
        var store = test.absolutePos(unit);
        var state = level.getBlockState(store);
        test.assertTrue(MachinePorts.resolve(level, store, state).with(MachinePorts.Role.POWER_OUT, DOWN)
                .write(level, store, state), "Turn outlet into the floor");
        test.setBlock(well, SUNWELL.get());
        var source = test.absolutePos(well);
        test.assertTrue(EnergyBuffer.storeJ(level, source, level.getBlockState(source), 4_000), "One motor stroke");
        var wire = POWER_CABLE.get();
        test.setBlock(unit.south(), wire);
        test.setBlock(unit.south(2), wire);
        test.setBlock(unit.south(2).below(), wire);
        for (int z = 2; z <= 8; z++) test.setBlock(unit.south(z).below(2), wire);
        test.setBlock(well.north().below(), wire);
        test.setBlock(well.north(), wire);
        test.setBlock(unit.below(), wire);
        test.setBlock(unit.below(2), wire);
        var preview = PowerCableBlock.inspect(level, store);
        test.assertTrue(preview != null && source.equals(preview.sourcePos()) && preview.hops() == 12,
                "The charge inlet must trace to the real solar turbine");
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 4_000,
                "Probing must not charge the store");
        test.runAfterDelay(15, () -> {
            test.assertValueEqual(EnergyBuffer.storedJ(level, store, level.getBlockState(store)), 2_000,
                    "One half-second charging window, not an immediate 4 kJ");
        });
        test.runAfterDelay(26, () -> {
            test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 0, "Tower debit");
            test.assertValueEqual(EnergyBuffer.storedJ(level, store, level.getBlockState(store)), 4_000, "Solar reserve");
            test.setBlock(well, POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.CHARGE, 3));
            var blocked = PowerCableBlock.inspect(level, store);
            test.assertTrue(blocked != null && blocked.finding() == PowerCableBlock.Finding.STEAM_ONLY,
                    "A second cabinet is still not a steam source");
            test.succeed();
        });
    }

    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var origin = new BlockPos(2, 2, 3);
        var at = new BlockPos(8, 2, 3);
        var wire = POWER_CABLE.get();
        test.setBlock(origin, wire);
        test.setBlock(origin.east(), wire);
        test.setBlock(at.south(), wire);
        test.setBlock(at.west(), wire);
        var src = test.absolutePos(origin);
        var dst = test.absolutePos(at);
        var note = GRID.read(new ModuleRule.Source(level, src, level.getBlockState(src), null, src::equals));
        test.assertValueEqual(GRID.sockets(wire.defaultBlockState(), note), ModuleRule.bit(EAST), "Only one broken joint");
        var cell = ELECTROLYSIS_CELL.get().defaultBlockState();
        var ports = MachinePorts.resolve(level, dst.north(), cell).with(MachinePorts.Role.POWER, SOUTH);
        var draft = new Draft(Map.of(dst.north(), cell), Map.of(dst.north(), ports));
        var site = new ModuleRule.Site(level, dst, wire.defaultBlockState(), note, Rotation.CLOCKWISE_90, null, draft);
        int mask = GRID.conflict(site);
        test.assertValueEqual(mask, ModuleRule.bit(WEST), "An unrelated bus is not the turned joint");
        var preview = GRID.place(site);
        test.assertTrue(PowerCableBlock.joined(preview, SOUTH) && PowerCableBlock.joined(preview, NORTH)
                && !PowerCableBlock.joined(preview, WEST), "Only the original link and the new cell may be joined");
        test.assertTrue(level.getBlockState(dst).isAir(), "No wire placed by review");
        test.setBlock(at.west(), net.minecraft.world.level.block.Blocks.AIR);
        test.assertValueEqual(GRID.conflict(site), 0, "Clear the stray bus");
        test.setBlock(at.south(), ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, SOUTH));
        test.assertValueEqual(GRID.conflict(site), ModuleRule.bit(SOUTH), "A cut conductor is not a load terminal");

        var p = new BlockPos(3, 1, 6);
        var unit = test.absolutePos(p);
        var shaft = SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, net.minecraft.core.Direction.Axis.Z);
        var driver = ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, NORTH)
                .setValue(ElectricMotorBlock.WORK, 14);
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST);
        test.setBlock(p, press);
        test.setBlock(p.south(), shaft);
        test.setBlock(p.south(2), driver);
        var selected = Set.of(unit, unit.south(), unit.south(2));
        test.assertValueEqual(GRID.shell(driver).getValue(ElectricMotorBlock.WORK), 0, "Motor credit stays behind");
        for (boolean fast : new boolean[]{false, true}) {
            var state = press.setValue(MechanicalPressBlock.UPGRADED, fast);
            var train = new ModuleRule.Source(level, unit, state, null, selected::contains);
            int watts = PowerModules.pressWatts(train);
            var plate = ModuleDemand.read(state, ModuleRule.Note.of(0, fast ? 1 : 0, watts));
            test.assertValueEqual(plate.milliItemsPerMinute(), fast ? 48_000 : 24_000, "Full-load plate rate");
            test.assertValueEqual(plate.watts(), 1_600, "Upgraded dies use half the work at twice the speed");
            test.assertValueEqual(plate.itemId(), Item.getId(IRON_PLATE.get()), "Plate, not held stock");
        }
        var partial = new ModuleRule.Source(level, unit, press, null, unit::equals);
        test.assertValueEqual(PowerModules.pressWatts(partial), 0, "The old motor lies outside the drawing");
        var auto = ModuleDemand.read(cell, ModuleRule.Note.EMPTY);
        test.assertTrue(auto.itemId() == 0 && auto.watts() == 2_000, "Do not infer the auto recipe from the last load");
        var fixed = ModuleDemand.read(cell, ModuleRule.Note.of(1));
        test.assertTrue(fixed.itemId() == Item.getId(ETCHED_CRYSTAL.get()) && fixed.milliItemsPerMinute() == 30_000,
                "Locked etching output");
        var jig = JIG_TABLE.get().defaultBlockState();
        var tray = TRANSFER_TRAY_ITEM.get();
        var blank = ModuleDemand.read(jig, ModuleRule.Note.EMPTY);
        test.assertTrue(blank.itemId() == 0 && blank.watts() == 1_000, "No die, no invented product");
        for (int paired = 0; paired < 2; paired++) {
            var station = ModuleDemand.read(jig, AssemblyModules.dial(tray, 2, paired));
            test.assertValueEqual(station.milliItemsPerMinute(), paired == 0 ? 60_000 : 120_000,
                    "Two trays leave the last station, not each station");
            test.assertValueEqual(station.itemId(), Item.getId(tray), "The loaded die sets the product");
            test.assertValueEqual(station.watts(), 1_000, "Continuous jig motor power");
        }
        var bed = ModuleDemand.read(LOCATOR_TABLE.get().defaultBlockState(), ModuleRule.Note.EMPTY);
        test.assertTrue(bed.itemId() == 0 && bed.milliItemsPerMinute() == 0 && bed.watts() == 1_000,
                "The first work position draws power, but passes only a clamped kit");
        var mated = ModuleDemand.read(jig, AssemblyModules.dial(tray, 2, 1));
        test.assertValueEqual(bed.watts() + mated.watts(), 2_000, "Two stations work at once at full duty");
        var arm = ModuleDemand.read(PICKER_ARM.get().defaultBlockState(), ModuleRule.Note.EMPTY);
        test.assertTrue(arm.itemId() == 0 && arm.watts() == 400, "An arm handles parts, never produces a second batch");
        var charged = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.CHARGE, 8);
        test.assertValueEqual(GRID.shell(charged).getValue(PowerAccumulatorBlock.CHARGE), 0, "No reserve copied");
        var tripped = THERMAL_BREAKER.get().defaultBlockState().setValue(ThermalBreakerBlock.OPEN, true)
                .setValue(ThermalBreakerBlock.HEAT, 1).setValue(ThermalBreakerBlock.RETRY, true);
        var reset = GRID.shell(tripped);
        test.assertTrue(!reset.getValue(ThermalBreakerBlock.OPEN) && reset.getValue(ThermalBreakerBlock.HEAT) == 0
                && reset.getValue(ThermalBreakerBlock.RETRY), "Keep reset policy but not heat or trip");
        test.succeed();
    }
}
