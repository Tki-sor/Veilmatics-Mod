package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.SteamMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SteamShaftGameTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "steam_shaft_partial_load");

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(ID, SteamShaftGameTests::partialLoad));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var structure = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");
        var data = new TestData<>(event.registerEnvironment(ID), structure, 120, 0, true);
        event.registerTest(ID, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, ID), data));
    }

    /// One fuel charge powers many partial deliveries. Do not stop the shaft between
    /// successful withdrawals or restart it while the player is merely probing the line.
    private static void partialLoad(GameTestHelper test) {
        var pos = new BlockPos(2, 1, 2);
        test.setBlock(pos.west(), Blocks.BARREL);
        test.setBlock(pos.above(), Blocks.BARREL);
        var water = test.getBlockEntity(pos.west(), BarrelBlockEntity.class);
        var fuel = test.getBlockEntity(pos.above(), BarrelBlockEntity.class);
        water.setItem(0, new ItemStack(Items.WATER_BUCKET));
        fuel.setItem(0, new ItemStack(Items.COAL));
        test.setBlock(pos, ContentRegistry.STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        test.setBlock(pos.east(), ContentRegistry.ELECTROLYSIS_CELL.get().defaultBlockState());
        var boiler = test.getBlockEntity(pos, ProcessBuffer.class);
        var generator = test.absolutePos(pos);
        var load = test.absolutePos(pos.east());
        var level = test.getLevel();
        var steps = test.startSequence();
        int debit = Electrical.STORAGE_STEP_J / 4;
        for (int i = 1; i <= 4; i++) {
            int expected = Electrical.STEAM_BATCH_J - i * debit;
            steps.thenExecuteAfter(i == 1 ? 2 : 10, () -> {
                int delivered = PowerCableBlock.transfer(level, load, Direction.WEST, debit, debit, true);
                test.assertValueEqual(delivered, debit, "low-load delivery");
                test.assertValueEqual(EnergyBuffer.storedJ(level, generator, level.getBlockState(generator)),
                        expected, "all unused energy stays at the boiler");
                test.assertValueEqual(boiler.mode(), ProcessBuffer.RUNNING, "active shaft");
                test.assertValueEqual(boiler.shaftJ(), debit, "shaft only advances by work already paid");
                float start = SteamMotion.radians(expected, boiler.shaftJ(), 0);
                float end = SteamMotion.radians(expected, boiler.shaftJ(), 10);
                test.assertTrue(Math.abs((end - start) - Math.PI / 4) < 0.001,
                        "2 kW turns the rotor by one eighth per delivery");
                test.assertValueEqual(boiler.sampleTick(), level.getGameTime(), "time of the actual delivery");
            });
        }
        steps.thenExecuteAfter(13, () -> {
            test.assertValueEqual(boiler.mode(), ProcessBuffer.IDLE, "no idle rotation");
            long stopped = boiler.sampleTick();
            int possible = PowerCableBlock.transfer(level, load, Direction.WEST, debit, debit, false);
            test.assertValueEqual(possible, debit, "power still available");
            test.assertValueEqual(boiler.sampleTick(), stopped, "probing a stopped boiler leaves it stopped");
            test.assertValueEqual(boiler.mode(), ProcessBuffer.IDLE, "no speculative motion");
            test.assertValueEqual(EnergyBuffer.storedJ(level, generator, level.getBlockState(generator)),
                    Electrical.STEAM_BATCH_J - Electrical.STORAGE_STEP_J, "no speculative charge");
        }).thenSucceed();
    }
}
