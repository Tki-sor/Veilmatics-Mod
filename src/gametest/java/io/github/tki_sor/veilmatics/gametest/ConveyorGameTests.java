package io.github.tki_sor.veilmatics.gametest;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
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
    private static final Identifier DRIVE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_drive");
    private static final Identifier RETROFIT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conveyor_retrofit");
    private static final Identifier RAMP_HOPPER = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "ramp_hopper_turn");
    private static final Identifier HOPPER_PLACEMENT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "ramp_hopper_placement");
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
            registry.register(DRIVE, ConveyorGameTests::drive);
            registry.register(RETROFIT, ConveyorGameTests::retrofit);
            registry.register(RAMP_HOPPER, ConveyorGameTests::rampHopper);
            registry.register(HOPPER_PLACEMENT, ConveyorGameTests::placeRampHopper);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(LINE);
        for (Identifier id : new Identifier[]{LINE, RAMPS, SPLIT, PLACEMENT, BREAK, DROP, HEAD_ON, DRIVE, RETROFIT, RAMP_HOPPER, HOPPER_PLACEMENT}) {
            var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void belt(GameTestHelper test, BlockPos pos, Direction facing) {
        test.setBlock(pos, ContentRegistry.BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, facing));
    }

    private static void drive(GameTestHelper test) {
        BlockPos normal = new BlockPos(2, 1, 1);
        BlockPos fast = normal.south(2);
        for (BlockPos pos : new BlockPos[]{normal, fast}) {
            test.setBlock(pos.west(), Blocks.BARREL);
            test.setBlock(pos.east(), Blocks.BARREL);
            test.getBlockEntity(pos.west(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, 12));
            belt(test, pos, Direction.EAST);
            test.assertBlockProperty(pos, TransportBlock.UPGRADED, false);
        }
        var player = test.makeMockPlayer(GameType.CREATIVE);
        GameType.CREATIVE.updatePlayerAbilities(player.getAbilities());
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(fast.north())));
        test.assertTrue(player.isWithinBlockInteractionRange(test.absolutePos(fast), 0), "创造玩家能触及测试皮带");
        player.setItemInHand(InteractionHand.MAIN_HAND, ContentRegistry.MOON_DRIVE.get().getDefaultInstance());
        test.useBlock(fast, player);
        test.assertValueEqual(player.getMainHandItem().getCount(), 1, "创造安装不扣料");
        test.assertBlockProperty(fast, TransportBlock.UPGRADED, true);
        var slowOutput = test.getBlockEntity(normal.east(), BarrelBlockEntity.class);
        var fastOutput = test.getBlockEntity(fast.east(), BarrelBlockEntity.class);

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(normal, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> {
                    checkTransit(test, normal, 8);
                    checkTransit(test, fast, 4);
                })
                .thenExecuteAfter(64, () -> {
                    test.assertValueEqual(slowOutput.countItem(Items.IRON_INGOT), 4, "普通带抽送四件");
                    test.assertValueEqual(fastOutput.countItem(Items.IRON_INGOT), 8, "同一时段驱动带抽送八件");
                })
                .thenWaitUntil(() -> test.assertValueEqual(slowOutput.countItem(Items.IRON_INGOT), 12, "普通带交付"))
                .thenExecuteAfter(16, () -> {
                    for (BlockPos pos : new BlockPos[]{normal, fast}) {
                        test.assertContainerEmpty(pos.west());
                        test.assertBlockProperty(pos, TransportBlock.OCCUPIED, false);
                        var output = test.getBlockEntity(pos.east(), BarrelBlockEntity.class);
                        test.assertValueEqual(output.countItem(Items.IRON_INGOT), 12, "货物总量守恒");
                    }
                    test.assertItemEntityNotPresent(Items.IRON_INGOT);
                })
                .thenSucceed();
    }

    private static void checkTransit(GameTestHelper test, BlockPos pos, int ticks) {
        var belt = test.getBlockEntity(pos, TransportBlockEntity.class);
        var registries = test.getLevel().registryAccess();
        var loaded = (TransportBlockEntity) BlockEntity.loadStatic(test.absolutePos(pos), test.getBlockState(pos),
                belt.saveWithFullMetadata(registries), registries);
        test.assertValueEqual(loaded.cargo().getItem(), Items.IRON_INGOT, "读档保留货物");
        test.assertValueEqual(loaded.travelTicks(), ticks, "读档保留入带时的速度");
        test.assertValueEqual(loaded.receivedAt(), belt.receivedAt(), "读档保留入带时刻");
    }

    private static void retrofit(GameTestHelper test) {
        BlockPos ramp = new BlockPos(2, 1, 2);
        BlockPos turn = ramp.east().above();
        test.setBlock(ramp.below(), Blocks.STONE);
        test.setBlock(ramp.west(), Blocks.BARREL);
        test.setBlock(turn.south(), Blocks.BARREL);
        var input = test.getBlockEntity(ramp.west(), BarrelBlockEntity.class);
        var output = test.getBlockEntity(turn.south(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        for (int i = 0; i < output.getContainerSize(); i++) output.setItem(i, new ItemStack(Items.STONE, 64));
        test.setBlock(ramp, ContentRegistry.BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.EAST).setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP));
        belt(test, turn, Direction.SOUTH);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(ramp.north())));
        test.assertTrue(player.isWithinBlockInteractionRange(test.absolutePos(ramp), 0), "生存玩家能触及测试坡带");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ContentRegistry.MOON_DRIVE.get(), 2));
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(ramp, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> {
                    var before = test.getBlockState(ramp);
                    var legacy = NbtUtils.writeBlockState(before);
                    legacy.getCompoundOrEmpty("properties").remove("upgraded");
                    var blocks = test.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
                    test.assertValueEqual(NbtUtils.readBlockState(blocks, legacy), before, "旧存档按普通坡带恢复");
                    test.useBlock(ramp, player);
                    test.useBlock(ramp, player);
                    test.assertValueEqual(player.getMainHandItem().getCount(), 1, "重复安装只扣一份");
                    test.assertValueEqual(test.getBlockState(ramp), before.setValue(TransportBlock.UPGRADED, true),
                            "原位安装保留方向、坡度和载货状态");
                    checkTransit(test, ramp, 8);
                })
                .thenExecuteAfter(48, () -> {
                    checkTransit(test, ramp, 4);
                    test.assertBlockProperty(turn, TransportBlock.OCCUPIED, true);
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 4, "快带接慢带堵塞时只缓存两件");
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "不覆盖满桶");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.IRON_INGOT), 6, "混速转角畅通后交付"))
                .thenExecute(() -> input.setItem(0, new ItemStack(Items.IRON_INGOT)))
                .thenWaitUntil(() -> test.assertBlockProperty(ramp, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> test.getLevel().destroyBlock(test.absolutePos(ramp), true))
                .thenExecuteAfter(2, () -> {
                    test.assertContainerEmpty(ramp.west());
                    test.assertItemEntityCountIs(Items.IRON_INGOT, ramp, 2, 1);
                    test.assertItemEntityCountIs(ContentRegistry.BELT_ITEM.get(), ramp, 2, 1);
                    test.assertItemEntityCountIs(ContentRegistry.MOON_DRIVE.get(), ramp, 2, 1);
                })
                .thenSucceed();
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
                    test.assertItemEntityNotPresent(ContentRegistry.MOON_DRIVE.get());
                })
                .thenSucceed();
    }

    private static void rampHopper(GameTestHelper test) {
        var east = new BlockPos(2,1,3);
        var eastHopper = east.east().above();
        var eastInput = east.west();
        var eastOutput = eastHopper.north();
        var south = new BlockPos(4,1,3);
        var southHopper = south.south().above();
        var southInput = south.north();
        var southOutput = southHopper.south();

        test.setBlock(eastInput, Blocks.BARREL);
        test.getBlockEntity(eastInput, BarrelBlockEntity.class).setItem(0, new ItemStack(Items.IRON_NUGGET, 2));
        test.setBlock(eastOutput, Blocks.BARREL);
        test.setBlock(southInput, Blocks.BARREL);
        test.getBlockEntity(southInput, BarrelBlockEntity.class).setItem(0, new ItemStack(Items.COPPER_NUGGET, 2));
        test.setBlock(southOutput, Blocks.CRAFTER);

        var rise = ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP);
        var hopper = Blocks.HOPPER.defaultBlockState();
        test.setBlock(east, rise.setValue(TransportBlock.FACING, Direction.EAST));
        test.setBlock(south, rise.setValue(TransportBlock.FACING, Direction.SOUTH));
        test.setBlock(eastHopper, hopper.setValue(HopperBlock.FACING, Direction.WEST));
        test.setBlock(southHopper, hopper.setValue(HopperBlock.FACING, Direction.SOUTH));

        var store = test.getBlockEntity(eastOutput, BarrelBlockEntity.class);
        var crafter = test.getBlockEntity(southOutput, CrafterBlockEntity.class);
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(east, TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(32, () -> {
                    test.assertBlockPresent(Blocks.AIR, east.above());
                    test.assertBlockPresent(Blocks.AIR, south.above());
                    test.assertBlockProperty(east, TransportBlock.OCCUPIED, true);
                    test.assertContainerEmpty(eastHopper);
                    test.assertContainerEmpty(eastOutput);
                    test.setBlock(eastHopper, hopper.setValue(HopperBlock.FACING, Direction.NORTH));
                })
                .thenWaitUntil(() -> {
                    test.assertValueEqual(store.countItem(Items.IRON_NUGGET), 2, "转向后送进侧边木桶");
                    test.assertValueEqual(crafter.countItem(Items.COPPER_NUGGET), 2, "同向横漏斗送进原版合成器");
                })
                .thenExecuteAfter(32, () -> {
                    test.assertContainerEmpty(eastInput);
                    test.assertContainerEmpty(eastHopper);
                    test.assertContainerEmpty(southInput);
                    test.assertContainerEmpty(southHopper);
                    test.assertBlockProperty(east, TransportBlock.OCCUPIED, false);
                    test.assertBlockProperty(south, TransportBlock.OCCUPIED, false);
                    test.assertValueEqual(store.countItem(Items.IRON_NUGGET), 2, "无逆流或重复投料");
                    test.assertValueEqual(crafter.countItem(Items.COPPER_NUGGET), 2, "原版合成器不自动触发");
                })
                .thenSucceed();
    }

    private static void placeRampHopper(GameTestHelper test) {
        var ramp = new BlockPos(2, 1, 3);
        var outlet = ramp.east().above();
        var storage = outlet.north();
        test.setBlock(ramp, ContentRegistry.BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.EAST).setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP));
        test.setBlock(ramp.west(), Blocks.BARREL);
        test.setBlock(storage, Blocks.BARREL);

        var server = test.getLevel();
        var player = new FakePlayer(server, new GameProfile(UUID.randomUUID(), "ramp-hopper-test"));
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(outlet.south(2))));
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, Items.HOPPER.getDefaultInstance());
        var barrelPos = test.absolutePos(storage);
        var center = Vec3.atCenterOf(barrelPos).add(0, 0, 0.499);
        var hit = server.clip(new ClipContext(player.getEyePosition(), center,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(barrelPos)
                && hit.getDirection() == Direction.SOUTH, "准星从玩家站位命中桶侧");
        var result = player.gameMode.useItemOn(player, server, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        test.assertTrue(result.consumesAction(), "潜行点收货桶侧面的原生放置");
        test.assertBlockPresent(Blocks.HOPPER, outlet);
        test.assertBlockProperty(outlet, HopperBlock.FACING, Direction.NORTH);
        test.assertTrue(player.getMainHandItem().isEmpty(), "只消耗实际放下的一个漏斗");

        test.getBlockEntity(ramp.west(), BarrelBlockEntity.class).setItem(0, Items.IRON_NUGGET.getDefaultInstance());
        var output = test.getBlockEntity(storage, BarrelBlockEntity.class);
        test.succeedWhen(() -> test.assertValueEqual(output.countItem(Items.IRON_NUGGET), 1, "手放的漏斗正常接货"));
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
                ContentRegistry.CHUTE.get(), ContentRegistry.MECHANICAL_LIFT.get()}) {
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
