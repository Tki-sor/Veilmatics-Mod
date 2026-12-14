package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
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

/** 复用空结构。满桶时检查每一格的存料，腾空后再次核对总量。 */
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ConveyorGameTests {
    private static final Identifier LINE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_line");
    private static final Identifier BREAK = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_break");
    private static final Identifier DROP = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_drop");
    private static final Identifier HEAD_ON = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_head_on");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private ConveyorGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(LINE, ConveyorGameTests::conveyorLine);
            registry.register(BREAK, ConveyorGameTests::breakBelt);
            registry.register(DROP, ConveyorGameTests::dropLine);
            registry.register(HEAD_ON, ConveyorGameTests::headOn);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(LINE);
        for (Identifier id : new Identifier[]{LINE, BREAK, DROP, HEAD_ON}) {
            var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void belt(GameTestHelper test, BlockPos pos, Direction facing) {
        test.setBlock(pos, ContentRegistry.BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, facing));
    }

    private static void conveyorLine(GameTestHelper test) {
        BlockPos first = new BlockPos(1, 1, 3);
        BlockPos chute = first.above();
        BlockPos turn = first.east(2);
        BlockPos[] path = {chute, first, first.east(), turn};
        test.setBlock(chute.above(), Blocks.BARREL);
        test.setBlock(turn.north(), Blocks.BARREL);
        var input = test.getBlockEntity(chute.above(), BarrelBlockEntity.class);
        var output = test.getBlockEntity(turn.north(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.COPPER_INGOT, 8));
        for (int i = 0; i < output.getContainerSize(); i++) {
            output.setItem(i, new ItemStack(Items.STONE, 64));
        }
        test.setBlock(chute, ContentRegistry.CHUTE.get());
        belt(test, first, Direction.EAST);
        belt(test, first.east(), Direction.EAST);
        belt(test, turn, Direction.NORTH);

        test.startSequence()
                .thenWaitUntil(() -> {
                    for (BlockPos pos : path) {
                        test.assertBlockProperty(pos, TransportBlock.OCCUPIED, true);
                    }
                })
                .thenExecuteAfter(32, () -> {
                    test.assertValueEqual(input.countItem(Items.COPPER_INGOT), 4, "满线应停止抽料");
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "不得覆盖满桶");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 8, "应交付八个铜锭"))
                .thenExecuteAfter(32, () -> {
                    test.assertContainerEmpty(chute.above());
                    for (BlockPos pos : path) {
                        test.assertBlockProperty(pos, TransportBlock.OCCUPIED, false);
                    }
                    test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 8, "不得重复交付");
                    test.assertItemEntityNotPresent(Items.COPPER_INGOT);
                })
                .thenSucceed();
    }

    private static void dropLine(GameTestHelper test) {
        BlockPos chute = new BlockPos(3, 2, 3);
        BlockPos source = chute.west(2);
        BlockPos target = chute.below().south();
        test.setBlock(source, Blocks.BARREL);
        test.setBlock(target, Blocks.BARREL);
        var input = test.getBlockEntity(source, BarrelBlockEntity.class);
        var output = test.getBlockEntity(target, BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        belt(test, chute.west(), Direction.EAST);
        test.setBlock(chute, ContentRegistry.CHUTE.get());
        belt(test, chute.below(), Direction.SOUTH);

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(chute, TransportBlock.OCCUPIED, true))
                .thenWaitUntil(() -> test.assertBlockProperty(chute.below(), TransportBlock.OCCUPIED, true))
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.IRON_INGOT), 3, "跨层应交付三个铁锭"))
                .thenExecuteAfter(24, () -> {
                    test.assertContainerEmpty(source);
                    test.assertValueEqual(output.countItem(Items.IRON_INGOT), 3, "跨层不得重复交付");
                    test.assertItemEntityNotPresent(Items.IRON_INGOT);
                })
                .thenSucceed();
    }

    private static void headOn(GameTestHelper test) {
        BlockPos start = new BlockPos(2, 1, 2);
        BlockPos end = start.east();
        test.setBlock(start.west(), Blocks.BARREL);
        var input = test.getBlockEntity(start.west(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.COPPER_INGOT, 2));
        belt(test, start, Direction.EAST);
        belt(test, end, Direction.WEST);

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(start, TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(24, () -> {
                    test.assertBlockProperty(start, TransportBlock.OCCUPIED, true);
                    test.assertBlockProperty(end, TransportBlock.OCCUPIED, false);
                    test.assertValueEqual(input.countItem(Items.COPPER_INGOT), 1, "相向带应保留原料并停止抽取");
                    test.setBlock(end.east(), Blocks.BARREL);
                    belt(test, end, Direction.EAST);
                })
                .thenWaitUntil(() -> {
                    var output = test.getBlockEntity(end.east(), BarrelBlockEntity.class);
                    test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 2, "转向后应交付原有物料");
                })
                .thenSucceed();
    }

    private static void breakBelt(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 2);
        test.setBlock(pos.below(), Blocks.STONE);
        test.setBlock(pos.west(), Blocks.BARREL);
        var input = test.getBlockEntity(pos.west(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        belt(test, pos, Direction.EAST);
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(pos, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> test.getLevel().destroyBlock(test.absolutePos(pos), true))
                .thenExecuteAfter(2, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 1, "拆机不应继续抽料");
                    test.assertItemEntityCountIs(Items.IRON_INGOT, pos, 2, 1);
                    test.assertItemEntityCountIs(ContentRegistry.BELT_ITEM.get(), pos, 2, 1);
                })
                .thenSucceed();
    }
}
