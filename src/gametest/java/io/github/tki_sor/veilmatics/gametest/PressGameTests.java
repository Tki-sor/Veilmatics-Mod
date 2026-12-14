package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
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
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** 在独立的 6×4×6 空结构中验证真实水流、方块计划刻和木桶交接。 */
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PressGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "water_driven_press");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private PressGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, PressGameTests::waterDrivenPress));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void waterDrivenPress(GameTestHelper test) {
        BlockPos press = new BlockPos(1, 1, 3);
        BlockPos axle = press.east();
        BlockPos wheel = axle.east();
        BlockState shaft = ContentRegistry.SHAFT.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        test.setBlock(press.south(), Blocks.BARREL);
        test.setBlock(press.north(), Blocks.BARREL);
        var input = test.getBlockEntity(press.south(), BarrelBlockEntity.class);
        var output = test.getBlockEntity(press.north(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 8));
        for (int i = 0; i < output.getContainerSize(); i++) {
            output.setItem(i, new ItemStack(Items.STONE, 64));
        }

        test.setBlock(press, ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH));
        test.setBlock(axle, shaft);
        test.setBlock(wheel, ContentRegistry.WATER_WHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));

        // 两格封闭水槽。水源距水车两格，只有自然流出的非源水能带动水车。
        test.setBlock(wheel.north(3), Blocks.STONE);
        for (int distance = 1; distance <= 2; distance++) {
            BlockPos channel = wheel.north(distance);
            test.setBlock(channel.below(), Blocks.STONE);
            test.setBlock(channel.east(), Blocks.STONE);
            test.setBlock(channel.west(), Blocks.STONE);
        }
        test.setBlock(wheel.north(2), Blocks.WATER);

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, 2))
                .thenExecute(() -> test.setBlock(axle, Blocks.AIR))
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, 2);
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 7, "断轴时不能继续扣料");
                    test.setBlock(axle, shaft);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.READY))
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.READY);
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 7, "堵塞时不能继续扣料");
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "堵塞时不得覆盖物品");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(ContentRegistry.IRON_PLATE.get()), 8, "应产出八张铁板"))
                .thenExecuteAfter(20, () -> {
                    test.assertContainerEmpty(press.south());
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertValueEqual(output.countItem(ContentRegistry.IRON_PLATE.get()), 8, "停机后不得重复交付");
                })
                .thenSucceed();
    }
}
