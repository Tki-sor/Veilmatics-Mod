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
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final PowerModules GRID = new PowerModules();
    private PowerModuleTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, PowerModuleTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 40, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private record Draft(Map<BlockPos, BlockState> shells, Map<BlockPos, MachinePorts> ports) implements ModuleRule.Draft {
        @Override public BlockState planned(BlockPos p) { return shells.get(p); }
        @Override public MachinePorts plannedPorts(BlockPos p) { return ports.get(p); }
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
