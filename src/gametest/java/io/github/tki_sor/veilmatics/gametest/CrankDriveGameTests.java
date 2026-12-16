package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SteamEngineBlock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import net.minecraft.world.level.block.RotatedPillarBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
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
public final class CrankDriveGameTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "steam_crank_two_storeys");

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(ID, CrankDriveGameTests::twoStoreys));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var structure = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");
        var data = new TestData<>(event.registerEnvironment(ID), structure, 245, 0, true);
        event.registerTest(ID, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, ID), data));
    }

    /// One boiler, no wire, two presses on different floors. Keep the
    /// second press hot-swappable without disturbing the boiler's valve.
    private static void twoStoreys(GameTestHelper test) {
        var engine = new BlockPos(2, 1, 2);
        var foot = engine.east(2);
        var loft = engine.above(2);
        var reservoir = engine.west(2);
        var firebox = engine.west().above();
        var level = test.getLevel();
        var origin = test.absolutePos(engine);
        test.setBlock(reservoir, Blocks.BARREL);
        test.setBlock(firebox, Blocks.BARREL);
        var water = test.getBlockEntity(reservoir, BarrelBlockEntity.class);
        var fuel = test.getBlockEntity(firebox, BarrelBlockEntity.class);
        water.setItem(0, new ItemStack(Items.WATER_BUCKET));
        fuel.setItem(0, new ItemStack(Items.COAL));
        test.setBlock(engine.west(), ContentRegistry.STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        test.setBlock(engine, ContentRegistry.STEAM_ENGINE.get().defaultBlockState()
                .setValue(SteamEngineBlock.FACING, Direction.EAST));
        var flywheel = test.getBlockEntity(engine, ProcessBuffer.class);
        test.setBlock(engine.east(), ContentRegistry.SHAFT.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        test.setBlock(engine.above(), ContentRegistry.SHAFT.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
        var first = press(test, foot);
        var second = press(test, loft);
        for (int i=0; i<first.getContainerSize(); i++) first.setItem(i, new ItemStack(Items.STONE, 64));
        var plate = ContentRegistry.IRON_PLATE.get();
        test.startSequence()
                .thenExecuteAfter(16, () -> {
                    test.assertTrue(!fuel.isEmpty(), "dead-end shaft and jammed press do not light the boiler");
                    test.assertValueEqual(flywheel.joules(), 0, "no idle winding");
                    first.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(first.countItem(plate), 1, "horizontal shaft delivers"))
                .thenExecute(() -> {
                    test.assertTrue(fuel.isEmpty() && water.getItem(0).is(Items.BUCKET), "one fuel and one bucket");
                    test.assertValueEqual(flywheel.joules(), 1400, "first ram: 5 kJ minus nine strokes");
                    test.assertValueEqual(second.countItem(plate), 0, "unconnected press stays still");
                    var state = level.getBlockState(origin);
                    test.assertTrue(MachinePorts.resolve(level, origin, state).with(MachinePorts.Role.SHAFT, Direction.UP)
                            .write(level, origin, state), "switch to the vertical shaft");
                })
                .thenWaitUntil(() -> test.assertBlockProperty(loft, MechanicalPressBlock.PROGRESS, 2))
                .thenExecute(() -> test.setBlock(engine.north(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(loft, MechanicalPressBlock.PROGRESS, 2);
                    test.assertValueEqual(flywheel.joules(), 600, "stopping locks the crank, not its reserve");
                    test.setBlock(engine.north(), Blocks.AIR);
                })
                .thenWaitUntil(() -> test.assertValueEqual(second.countItem(plate), 1, "vertical shaft delivers"))
                .thenExecuteAfter(12, () -> {
                    test.assertValueEqual(flywheel.joules(), 2800, "only two admissions for 18 strikes");
                    test.assertBlockProperty(engine.west(), SteamGeneratorBlock.CHARGE, 6);
                    test.assertValueEqual(first.countItem(plate), 1, "no redelivery");
                }).thenSucceed();
    }

    private static BarrelBlockEntity press(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos.south(), Blocks.BARREL);
        test.setBlock(pos.north(), Blocks.BARREL);
        test.getBlockEntity(pos.south(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT));
        test.setBlock(pos, ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH));
        return test.getBlockEntity(pos.north(), BarrelBlockEntity.class);
    }
}
