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
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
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
    private static final Identifier RAMPS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_ramps");
    private static final Identifier SPLIT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_split");
    private static final Identifier PLACEMENT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_placement");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private ConveyorGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(RAMPS, ConveyorGameTests::ramps);
            registry.register(SPLIT, ConveyorGameTests::split);
            registry.register(PLACEMENT, ConveyorGameTests::placement);
            registry.register(LINE, ConveyorGameTests::conveyorLine);
            registry.register(BREAK, ConveyorGameTests::breakBelt);
            registry.register(DROP, ConveyorGameTests::dropLine);
            registry.register(HEAD_ON, ConveyorGameTests::headOn);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(LINE);
        for (Identifier id : new Identifier[]{LINE, RAMPS, SPLIT, PLACEMENT, BREAK, DROP, HEAD_ON}) {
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

    private static void ramps(GameTestHelper test) {
        BlockPos first = new BlockPos(1, 1, 2);
        BlockPos[] path = {first, first.east().above(), first.east(2).above(), first.east(3)};
        BlockPos end = first.east(4);
        test.setBlock(first.west(), Blocks.BARREL);
        test.setBlock(end, Blocks.BARREL);
        var input = test.getBlockEntity(first.west(), BarrelBlockEntity.class);
        var output = test.getBlockEntity(end, BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        for (int i = 0; i < path.length; i++) {
            test.setBlock(path[i], ContentRegistry.BELT.get().defaultBlockState()
                    .setValue(TransportBlock.FACING, Direction.EAST)
                    .setValue(TransportBlock.SLOPE, i < 2 ? TransportBlock.Slope.UP : TransportBlock.Slope.DOWN));
        }
        test.setBlock(path[2].above(), Blocks.STONE);
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(path[1], TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(32, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 4, "净空受阻应停在坡顶");
                    test.assertContainerEmpty(end);
                    test.assertBlockProperty(path[2], TransportBlock.OCCUPIED, false);
                    test.setBlock(path[2].above(), Blocks.AIR);
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.IRON_INGOT), 6, "连续跨层交付"))
                .thenExecuteAfter(32, () -> {
                    test.assertContainerEmpty(first.west());
                    for (BlockPos pos : path) {
                        test.assertBlockProperty(pos, TransportBlock.OCCUPIED, false);
                    }
                    test.assertValueEqual(output.countItem(Items.IRON_INGOT), 6, "连续坡带物料守恒");
                    test.assertItemEntityNotPresent(Items.IRON_INGOT);
                })
                .thenSucceed();
    }

    private static void split(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 2);
        test.setBlock(pos, ContentRegistry.SPLITTER.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.EAST));
        test.setBlock(pos.west(), Blocks.BARREL);
        var input = test.getBlockEntity(pos.west(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        BarrelBlockEntity[] outputs = new BarrelBlockEntity[3];
        int index = 0;
        for (BlockPos target : new BlockPos[]{pos.east(), pos.north(), pos.south()}) {
            test.setBlock(target, Blocks.BARREL);
            var box = test.getBlockEntity(target, BarrelBlockEntity.class);
            outputs[index++] = box;
            for (int i = 0; i < box.getContainerSize(); i++) {
                box.setItem(i, new ItemStack(Items.STONE, 64));
            }
        }
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(pos, TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(32, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 5, "全堵时只保留一件");
                    outputs[1].clearContent();
                    outputs[2].clearContent();
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(outputs[1].countItem(Items.IRON_INGOT), 3, "跳过堵塞正面");
                    test.assertValueEqual(outputs[2].countItem(Items.IRON_INGOT), 3, "左右均分");
                })
                .thenExecute(() -> {
                    outputs[0].clearContent();
                    input.setItem(0, new ItemStack(Items.COPPER_INGOT, 6));
                })
                .thenExecuteAfter(144, () -> {
                    for (var output : outputs) {
                        test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 2, "三向轮询");
                    }
                    test.assertBlockProperty(pos, TransportBlock.OCCUPIED, false);
                    test.assertContainerEmpty(pos.west());
                    test.assertItemEntityNotPresent(Items.COPPER_INGOT);
                })
                .thenSucceed();
    }

    private static void placement(GameTestHelper test) {
        BlockPos support = test.absolutePos(new BlockPos(2, 1, 2));
        test.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        var stack = ContentRegistry.BELT_ITEM.get().getDefaultInstance();
        for (Direction face : Direction.values()) {
            double y = face.getAxis() == Direction.Axis.Y ? 0.5 : 0.25;
            Vec3 center = Vec3.atBottomCenterOf(support).add(0, y, 0)
                    .add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (var slope : TransportBlock.Slope.values()) {
                    Vec3 hit = center.add(TransportBlock.placementOffset(face, facing, slope));
                    var context = new BlockPlaceContext(test.getLevel(), null, InteractionHand.MAIN_HAND, stack,
                            new BlockHitResult(hit, face, support, false));
                    var state = ContentRegistry.BELT.get().getStateForPlacement(context);
                    if (face == Direction.DOWN && slope != TransportBlock.Slope.FLAT) {
                        test.assertTrue(state == null, "支撑占用上方净空时禁止坡带");
                    } else {
                        test.assertTrue(state != null, "应允许此支撑面");
                        test.assertValueEqual(state.getValue(TransportBlock.FACING), facing, "朝向");
                        test.assertValueEqual(state.getValue(TransportBlock.SLOPE), slope, "坡向");
                    }
                }
            }
        }
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var corner = new BlockHitResult(Vec3.atBottomCenterOf(support).add(0.4, 1, 0.25), Direction.UP, support, false);
        var hand = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, corner);
        test.assertValueEqual(ContentRegistry.BELT.get().getStateForPlacement(hand).getValue(TransportBlock.SLOPE),
                TransportBlock.Slope.FLAT, "普通手放边缘不误建坡带");
        player.setShiftKeyDown(true);
        test.assertValueEqual(ContentRegistry.BELT.get().getStateForPlacement(hand).getValue(TransportBlock.SLOPE),
                TransportBlock.Slope.UP, "潜行时可选坡向");
        player.setShiftKeyDown(false);
        test.setBlock(new BlockPos(2, 1, 2), ContentRegistry.BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.EAST)
                .setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP));
        for (var block : new TransportBlock[]{ContentRegistry.BELT.get(), ContentRegistry.SPLITTER.get(),
                ContentRegistry.CHUTE.get()}) {
            var above = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, block.asItem().getDefaultInstance(), corner);
            test.assertTrue(block.getStateForPlacement(above) == null, "物流方块不得占用已有坡带上方");
        }
        player.setPos(Vec3.atBottomCenterOf(support.east(3)));
        var point = Vec3.atBottomCenterOf(support).add(0.5, 1.25, 0)
                .add(TransportBlock.placementOffset(Direction.EAST, Direction.EAST, TransportBlock.Slope.UP));
        var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(point, Direction.EAST, support, false));
        var item = ContentRegistry.BELT_ITEM.get();
        test.setBlock(new BlockPos(4, 2, 2), Blocks.STONE);
        test.assertTrue(item.updatePlacementContext(context) == null, "不能穿墙续建");
        test.setBlock(new BlockPos(4, 2, 2), Blocks.AIR);
        test.assertTrue(item.place(context).consumesAction(), "从高端续建");
        test.assertTrue(stack.isEmpty(), "续建消耗一件");
        test.assertBlockProperty(new BlockPos(3, 2, 2), TransportBlock.SLOPE, TransportBlock.Slope.UP);
        test.succeed();
    }
}
