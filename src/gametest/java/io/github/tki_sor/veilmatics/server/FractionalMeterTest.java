package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CHARGED_MOON_CELL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ELECTROLYSIS_CELL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ELECTRIC_MOTOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.MOON_CELL_GENERATOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_ACCUMULATOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER_OUT;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class FractionalMeterTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "power_terminal_reserve");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(7, 3, 3);
    private FractionalMeterTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, FractionalMeterTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    /// The last fraction after a whole release must remain visible, even with
    /// no next batch available. A motor still needs one complete 4 kJ stroke.
    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var supplies = java.util.List.of(STEAM_GENERATOR.get(), MOON_CELL_GENERATOR.get(), POWER_ACCUMULATOR.get());
        for (int i = 0; i < supplies.size(); ++i) {
            var socket = SITE.south(i * 3);
            var meter = socket.west();
            var outlet = socket.west(2);
            var load = test.absolutePos(socket);
            var wire = test.absolutePos(meter);
            var source = test.absolutePos(outlet);
            test.setBlock(socket, ELECTRIC_MOTOR.get().defaultBlockState()
                    .setValue(ElectricMotorBlock.FACING, Direction.EAST));
            test.setBlock(meter, POWER_CABLE.get());
            test.setBlock(outlet, supplies.get(i).defaultBlockState()
                    .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
            var state = level.getBlockState(source);
            test.assertTrue(EnergyBuffer.storeJ(level, source, state, 913), "Seed 913 J below first comparator step");
            var whole = PowerCableBlock.inspect(level, load);
            test.assertTrue(whole != null && whole.source() == null, "No full stroke on the motor");
            test.assertTrue(!PowerCableBlock.canDraw(level, load), "913 J cannot start the motor");
            var preview = ElectricMotorBlock.step(level, load, Direction.EAST, false, null, null,
                    MechanicalPressBlock.DriveIntent.PREVIEW);
            test.assertTrue(preview == MechanicalPressBlock.Drive.MOTOR_POWER, "No 4 kJ charge");
            test.assertValueEqual(PowerCircuit.requestedW(level, load), 0, "Inspection makes no bid");
            var attempt = ElectricMotorBlock.step(level, load, Direction.EAST, false, null, null,
                    MechanicalPressBlock.DriveIntent.RUN);
            test.assertTrue(attempt == MechanicalPressBlock.Drive.MOTOR_POWER, "A real stroke asks for a whole charge");
            test.assertValueEqual(PowerCircuit.requestedW(level, load), 8000, "One 4 kJ charge requested");
            test.assertValueEqual(PowerCircuit.actualW(level, load), 0, "No fake motor supply");
            test.assertValueEqual(PowerCircuit.requestedW(level, wire), 0, "No reservation on shared wire");
            test.assertValueEqual(EnergyBuffer.storedJ(level, source, state), 913, "Partial charge still usable");
            var probe = PowerCableBlock.inspect(level, wire);
            test.assertTrue(probe != null && source.equals(probe.sourcePos()), "Wire sees remaining charge");
            test.setBlock(socket, ELECTROLYSIS_CELL.get());
            var cell = level.getBlockState(load);
            test.assertTrue(MachinePorts.resolve(level, load, cell).with(POWER, Direction.WEST)
                    .write(level, load, cell), "Face west");
            var trace = PowerCableBlock.inspect(level, load);
            test.assertTrue(trace != null && trace.hops() == 1 && source.equals(trace.sourcePos()),
                    "Incremental load sees 913 J");
            test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, false), 913, "Partial work preview");
            var generator = MachinePorts.resolve(level, source, state);
            test.assertTrue(generator.with(POWER_OUT, Direction.NORTH).write(level, source, state), "Reverse socket");
            var reversed = PowerCableBlock.inspect(level, wire);
            test.assertTrue(reversed != null && reversed.source() == null, "Reserve still respects output side");
            test.assertTrue(generator.write(level, source, state), "Restore socket");
            test.setBlock(outlet.below(), Blocks.REDSTONE_BLOCK);
            var locked = PowerCableBlock.inspect(level, load);
            test.assertTrue(locked != null && locked.source() == null, "Reserve obeys redstone lock");
            test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, true), 0, "Locked");
            test.setBlock(outlet.below(), Blocks.AIR);
            test.assertValueEqual(EnergyBuffer.storedJ(level, source, state), 913, "Meter spends nothing");
            test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, true), 913, "Last partial work");
            test.assertValueEqual(EnergyBuffer.storedJ(level, source, state), 0, "No charge left");
            var empty = PowerCableBlock.inspect(level, load);
            test.assertTrue(empty != null && empty.source() == null, "Reserve is no longer advertised");
        }
        returnGate(test, SITE.west(5));
        test.succeed();
    }

    private static void returnGate(GameTestHelper test, BlockPos cell) {
        var level = test.getLevel();
        var pos = test.absolutePos(cell);
        var state = MOON_CELL_GENERATOR.get().defaultBlockState().setValue(MoonCellGeneratorBlock.FACING, Direction.NORTH);
        test.setBlock(cell, state);
        test.setBlock(cell.south(), Blocks.BARREL);
        test.setBlock(cell.above(), Blocks.BARREL);
        var feed = MechanicalPressBlock.inventory(level, pos.south());
        var full = MechanicalPressBlock.inventory(level, pos.above());
        feed.setItem(0, CHARGED_MOON_CELL.get().getDefaultInstance());
        for (int i = 0; i < full.getContainerSize(); i++) full.setItem(i, Blocks.STONE.asItem().getDefaultInstance());
        var rotor = (MoonArmature) level.getBlockEntity(pos);
        long now = level.getGameTime();
        test.assertFalse(MoonCellGeneratorBlock.canDraw(level, pos, Direction.NORTH), "No return slot");
        test.assertTrue(rotor.refusal(now) == null, "A probe cannot trip the return stop");
        test.assertFalse(MoonCellGeneratorBlock.draw(level, pos, Direction.NORTH), "No exchange on refusal");
        test.assertTrue(rotor.refusal(now) == Port.UP && !rotor.live(now), "Only the top rim reports a fault");
        test.assertTrue(rotor.refusal(now + 100) == null, "An abandoned request expires");
        var rebound = MachinePorts.resolve(level, pos, state).with(MachinePorts.Role.FUEL, Direction.EAST);
        test.assertTrue(rebound.write(level, pos, state), "Redirect the spent cell");
        test.assertTrue(rotor.refusal(now) == null, "Moving a socket clears its previous fault");
        test.setBlock(cell.east(), Blocks.BARREL);
        test.assertTrue(MoonCellGeneratorBlock.draw(level, pos, Direction.NORTH), "The same cell can now power the line");
        test.assertTrue(rotor.live(now) && rotor.refusal(now) == null, "Work supersedes an old refusal");
    }
}
