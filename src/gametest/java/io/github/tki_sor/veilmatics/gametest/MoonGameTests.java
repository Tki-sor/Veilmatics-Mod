package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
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

/** 在独立的 6×4×6 空结构中验证室内储能、堵塞恢复和连续出料。 */
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MoonGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "moon_infusion");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private MoonGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, MoonGameTests::moonInfusion));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void moonInfusion(GameTestHelper test) {

        BlockPos pos = new BlockPos(2, 1, 2);
        test.setBlock(pos.above(), Blocks.STONE);
        test.setBlock(pos.south(), Blocks.BARREL);
        test.setBlock(pos.north(), Blocks.BARREL);
        var input = test.getBlockEntity(pos.south(), BarrelBlockEntity.class);
        var output = test.getBlockEntity(pos.north(), BarrelBlockEntity.class);
        var plate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.MOON_STEEL.get();
        input.setItem(0, new ItemStack(plate, 3));
        for (int i = 0; i < output.getContainerSize(); i++) {
            output.setItem(i, new ItemStack(Items.STONE, 64));
        }
        test.setBlock(pos, ContentRegistry.MOON_INFUSER.get().defaultBlockState()
                .setValue(MoonInfuserBlock.CHARGE, 2));
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 4))
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(input.countItem(plate), 2, "堵塞不再进料");
                    test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 1);
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "不能覆盖库存");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 2, "应连续交付两块魔钢"))
                .thenExecuteAfter(60, () -> {
                    test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
                    test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 0);
                    test.assertValueEqual(input.countItem(plate), 1, "缺能不进料");
                    test.assertValueEqual(output.countItem(steel), 2, "不重复交付");
                })
                .thenSucceed();
    }
}
