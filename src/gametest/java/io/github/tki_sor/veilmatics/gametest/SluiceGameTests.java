package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** 在独立的 6×4×6 空结构中验证流动水、满箱暂停和铜粒出料。 */
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SluiceGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "flowing_sluice");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private SluiceGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, SluiceGameTests::flowingSluice));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void flowingSluice(GameTestHelper test) {


        BlockPos pos = new BlockPos(2, 1, 3);
        test.setBlock(pos.below(), Blocks.BARREL);
        var output = test.getBlockEntity(pos.below(), BarrelBlockEntity.class);
        var copper = ContentRegistry.SLUICE.get().defaultBlockState()
                .setValue(SluiceBlock.CYCLE, 3).setValue(SluiceBlock.SECONDS, 19);
        test.setBlock(pos, copper);
        test.setBlock(pos.north(3), Blocks.STONE);
        for (int i = 1; i <= 2; i++) {
            BlockPos channel = pos.north(i);
            test.setBlock(channel.below(), Blocks.STONE);
            test.setBlock(channel.east(), Blocks.STONE);
            test.setBlock(channel.west(), Blocks.STONE);
        }
        test.setBlock(pos.north(), Blocks.WATER);
        test.startSequence()
                .thenExecuteAfter(25, () -> {
                    test.assertContainerEmpty(pos.below());
                    for (int i = 0; i < output.getContainerSize(); i++) {
                        output.setItem(i, new ItemStack(Items.STONE, 64));
                    }
                    test.setBlock(pos.north(), Blocks.AIR);
                    test.setBlock(pos.north(2), Blocks.WATER);
                })
                .thenExecuteAfter(40, () -> {
                    test.assertBlockProperty(pos, SluiceBlock.SECONDS, 19);
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "满箱暂停");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.COPPER_NUGGET), 1, "第四粒应为铜"))
                .thenExecute(() -> {
                    test.assertBlockProperty(pos, SluiceBlock.SECONDS, 0);
                    test.assertBlockProperty(pos, SluiceBlock.CYCLE, 0);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(output.countItem(Items.COPPER_NUGGET), 1, "不能重复交付");
                    test.assertValueEqual(output.countItem(Items.IRON_NUGGET), 0, "下一粒铁未完成");
                    test.assertBlockProperty(pos, SluiceBlock.SECONDS, 2);
                })
                .thenSucceed();
    }
}
