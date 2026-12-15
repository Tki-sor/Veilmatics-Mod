package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ELECTROLYSIS_CELL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;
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
public final class PowerFrontierTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "power_mesh_rewire");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(11, 3, 3);
    private PowerFrontierTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, PowerFrontierTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    /// Exercise the full 64-node looped frontier. The previous successful walk may
    /// not keep a reference to a removed cable or a port that has since changed.
    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var load = test.absolutePos(SITE);
        var stove = SITE.west(9).south(7);
        var source = test.absolutePos(stove);
        test.setBlock(SITE, ELECTROLYSIS_CELL.get());
        var loadState = level.getBlockState(load);
        var machine = MachinePorts.resolve(level, load, loadState).with(POWER, Direction.WEST);
        test.assertTrue(machine.write(level, load, loadState), "West grid socket");
        for (int x = 1; x <= 8; ++x) for (int z = 0; z < 8; ++z)
            test.setBlock(SITE.west(x).south(z), POWER_CABLE.get());
        test.setBlock(stove, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.CHARGE, 7).setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        var state = level.getBlockState(source);
        var generator = MachinePorts.resolve(level, source, state);
        for (int i = 0; i < 3; ++i) {
            var read = PowerCableBlock.inspect(level, load);
            test.assertTrue(read != null && read.hops() == 15 && source.equals(read.sourcePos()), "Reach far corner");
            test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, false), 1000, "Preview 1 kJ");
            test.setBlock(SITE.west(), Blocks.AIR);
            test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, false), 0, "Wire removed");
            test.setBlock(SITE.west(), POWER_CABLE.get());
            test.assertTrue(generator.with(POWER_OUT, Direction.NORTH).write(level, source, state), "Rotate output");
            test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, false), 0, "Outlet changed");
            test.assertTrue(generator.write(level, source, state), "Restore outlet");
        }
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, state), 28_000, "Preview never spends power");
        test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, true), 1000, "Supply one step");
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 27_000, "Only one draw");
        test.assertValueEqual(PowerCircuit.actualW(level, load), 2000, "2 kW measured at receiver");
        test.succeed();
    }
}
