package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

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
public final class ShaftForkTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "shaft_fork_handoff");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(5, 3, 3);
    private ShaftForkTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, ShaftForkTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static BarrelBlockEntity bin(GameTestHelper test, BlockPos p) {
        test.setBlock(p, Blocks.BARREL);
        return (BarrelBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(p));
    }

    /// Two presses on a common motor must finish exactly two upgraded
    /// billets, including the half-finished one parked by the selector.
    private static void check(GameTestHelper test) {
        var motor = SITE.south();
        var bank = SITE.south(3);
        var a = SITE.west();
        var b = SITE.east(2);
        var level = test.getLevel();
        test.setBlock(motor, ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, Direction.NORTH));
        test.setBlock(motor.south(), POWER_CABLE.get());
        test.setBlock(bank, POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(PowerAccumulatorBlock.CHARGE, 1));
        var source = test.absolutePos(bank);
        test.assertTrue(EnergyBuffer.storeJ(level, source, level.getBlockState(source), Electrical.MOTOR_J), "Seed one start");
        var linked = SHAFT_FORK.get().defaultBlockState();
        test.setBlock(SITE, linked);
        test.setBlock(SITE.east(), SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        var pa = bin(test, a.north());
        var pb = bin(test, b.north());
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, Direction.NORTH)
                .setValue(MechanicalPressBlock.UPGRADED, true);
        for (var at : java.util.List.of(a, b)) {
            bin(test, at.south()).setItem(0, new ItemStack(Items.IRON_INGOT));
            test.setBlock(at, press);
        }
        test.runAfterDelay(11, () -> {
            int left = test.getBlockState(a).getValue(MechanicalPressBlock.PROGRESS);
            int right = test.getBlockState(b).getValue(MechanicalPressBlock.PROGRESS);
            test.assertTrue(left > 0 && left == right, "Both branches work in parallel");
            var reader = ModuleBench.read(level, test.absolutePos(a));
            test.assertTrue(reader.items() == 0 && reader.watts() < 0 && reader.stop() == ModuleBench.Stop.CALIBRATING,
                    "The press has started a billet, not shipped it or drawn from a second grid");
            test.assertValueEqual(ModuleBench.read(level, test.absolutePos(motor)).watts(),
                    2 * Electrical.MOTOR_J, "One electrical start, even with both branches in motion");
            test.assertBlockProperty(motor, ElectricMotorBlock.WORK, 18 - left - right);
            test.setBlock(SITE, linked.setValue(ShaftForkBlock.PAWL, ShaftForkBlock.LEFT));
        });
        test.runAfterDelay(47, () -> {
            test.assertValueEqual(pa.countItem(IRON_PLATE.get()), 1, "Driven left billet");
            test.assertValueEqual(pb.countItem(IRON_PLATE.get()), 0, "Right die held");
            int right = test.getBlockState(b).getValue(MechanicalPressBlock.PROGRESS);
            var running = ModuleBench.read(level, test.absolutePos(a));
            var held = ModuleBench.read(level, test.absolutePos(b));
            test.assertTrue(running.items() == 1 && running.milliItemsPerMinute() == 0,
                    "One delivery is not evidence for a sustained rate");
            test.assertTrue(held.items() == 0 && held.stop() == ModuleBench.Stop.PAUSED,
                    "Open clutch, not missing iron or a blocked store");
            test.assertBlockProperty(motor, ElectricMotorBlock.WORK, 9 - right);
            test.setBlock(SITE.above(), Blocks.REDSTONE_BLOCK);
            test.assertBlockProperty(SITE, ShaftForkBlock.POWERED, true);
        });
        test.runAfterDelay(92, () -> {
            test.assertValueEqual(pa.countItem(IRON_PLATE.get()), 1, "No duplicate left plate");
            test.assertValueEqual(pb.countItem(IRON_PLATE.get()), 1, "Right die resumed on redstone");
            var resumed = ModuleBench.read(level, test.absolutePos(b));
            test.assertTrue(resumed.items() == 1 && resumed.stop() != ModuleBench.Stop.PAUSED,
                    "Block updates retire the transient clutch alert");
            test.assertBlockProperty(motor, ElectricMotorBlock.WORK, 0);
            test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 0, "One start consumed");
            test.succeed();
        });
    }
}
