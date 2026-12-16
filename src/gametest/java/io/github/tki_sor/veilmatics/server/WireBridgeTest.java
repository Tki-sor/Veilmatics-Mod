package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ELECTROLYSIS_CELL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.WIRE_BRIDGE;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER_OUT;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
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
public final class WireBridgeTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "wire_bridge_load");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private WireBridgeTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, WireBridgeTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static BlockPos port(GameTestHelper test, BlockPos local, Direction face, boolean source) {
        var level = test.getLevel();
        var pos = test.absolutePos(local);
        test.setBlock(local, source
                ? STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE, 7)
                : ELECTROLYSIS_CELL.get().defaultBlockState());
        var state = level.getBlockState(pos);
        var configured = MachinePorts.resolve(level, pos, state).with(source ? POWER_OUT : POWER, face);
        test.assertTrue(configured.write(level, pos, state), "Power face " + face);
        return pos;
    }

    private static void plane(GameTestHelper test, BlockPos at, Direction axis, Direction over, Direction under) {
        var level = test.getLevel();
        var joint = test.absolutePos(at);
        var state = WIRE_BRIDGE.get().defaultBlockState().setValue(WireBridgeBlock.AXIS, axis.getAxis());
        test.setBlock(at, state);
        var load = port(test, at.relative(over), over.getOpposite(), false);
        var lower = port(test, at.relative(under), under.getOpposite(), false);
        var blocked = port(test, at.relative(axis), axis.getOpposite(), false);
        var first = port(test, at.relative(over.getOpposite()), over, true);
        test.assertValueEqual(PowerCableBlock.transfer(level, lower, null, 4000, 4000, false), 0, "No turn");
        test.assertValueEqual(PowerCableBlock.transfer(level, blocked, null, 4000, 4000, false), 0, "Blank side");
        var second = port(test, at.relative(under.getOpposite()), under, true);
        test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 4000, 4000, true), 4000, "First motor");
        test.assertValueEqual(PowerCircuit.laneW(level, joint, true), 0, "Independent meter");
        test.assertValueEqual(PowerCableBlock.transfer(level, lower, null, 4000, 4000, true), 4000, "Second motor");
        test.assertValueEqual(PowerCableBlock.transfer(level, lower, null, 1, 1, false), 0, "Lower saturated");
        test.assertValueEqual(EnergyBuffer.storedJ(level, first, level.getBlockState(first)), 24_000, "Upper coal");
        test.assertValueEqual(EnergyBuffer.storedJ(level, second, level.getBlockState(second)), 24_000, "Lower coal");
        for (boolean lane : new boolean[]{true, false})
            test.assertValueEqual(PowerCircuit.laneW(level, joint, lane), 8000, "Rated independently");
    }

    private static void check(GameTestHelper test) {
        plane(test, new BlockPos(3, 3, 3), Direction.UP, Direction.EAST, Direction.SOUTH);
        plane(test, new BlockPos(8, 3, 3), Direction.EAST, Direction.SOUTH, Direction.UP);
        plane(test, new BlockPos(3, 3, 9), Direction.SOUTH, Direction.EAST, Direction.UP);

        /// A real outside loop is the only way two ports may be joined here.
        /// Follow both lanes of the same block once, not an 8 kW short circuit.
        var level = test.getLevel();
        var at = new BlockPos(10, 3, 9);
        test.setBlock(at, WIRE_BRIDGE.get());
        var load = port(test, at.east(), Direction.WEST, false);
        var first = port(test, at.north(), Direction.SOUTH, true);
        for (int i = 1; i <= 2; i++) {
            test.setBlock(at.west(i), POWER_CABLE.get());
            test.setBlock(at.south(i), POWER_CABLE.get());
            test.setBlock(at.west(2).south(i), POWER_CABLE.get());
        }
        test.setBlock(at.south(2).west(), POWER_CABLE.get());
        var reading = PowerCableBlock.inspect(level, load);
        test.assertTrue(reading != null && reading.hops() == 9 && first.equals(reading.sourcePos()), "Go around");
        test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, true), 1000, "Pay once");
        test.assertValueEqual(EnergyBuffer.storedJ(level, first, level.getBlockState(first)), 27_000, "No duplicate");
        for (boolean lane : new boolean[]{true, false})
            test.assertValueEqual(PowerCircuit.laneW(level, test.absolutePos(at), lane), 2000, "Both passes metered");
        test.succeed();
    }
}
