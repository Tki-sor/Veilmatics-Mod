package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.world.item.Items.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// 从营地原料开始。场地、木桶和昼夜由测试布置，所有模组物品均须合成或加工。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MidgameGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_from_raw_ore");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SMELTER = new BlockPos(5, 1, 2);
    private static final BlockPos PRESS = new BlockPos(1, 1, 5);
    private static final BlockPos ALLOY = new BlockPos(5, 1, 7);
    private static final BlockPos INDOOR = new BlockPos(9, 1, 7);
    private static final BlockPos OUTDOOR = INDOOR.north(3);

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry ->
                registry.register(TEST, test -> new MidgameGameTests(test).run()));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), Level.OVERWORLD, TEMPLATE,
                18_000, 5, true, Rotation.NONE, false, 1, 1, true, 0);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private final GameTestHelper test;
    private final Player player;
    private final SimpleContainer stock = new SimpleContainer(27);
    private long firstPlateTick;

    private MidgameGameTests(GameTestHelper test) {
        this.test = test;
        player = test.makeMockPlayer(GameType.SURVIVAL);
    }

    private void run() {
        long originalTime = test.getLevel().getOverworldClockTime();
        test.setBlock(SMELTER, Blocks.FURNACE);
        var furnace = test.getBlockEntity(SMELTER, FurnaceBlockEntity.class);
        furnace.setItem(0, new ItemStack(RAW_IRON, 39));
        furnace.setItem(1, new ItemStack(COAL, 7));
        for (var item : new ItemStack[]{new ItemStack(RAW_COPPER, 11), new ItemStack(COAL),
                new ItemStack(AMETHYST_SHARD, 3), new ItemStack(OAK_PLANKS, 11),
                new ItemStack(COBBLESTONE, 12), new ItemStack(BARREL, 2), new ItemStack(FURNACE)}) {
            store(item);
        }
        var route = test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(furnace.countItem(IRON_INGOT), 39, "冶炼铁矿"))
                .thenExecute(() -> {
                    store(furnace.removeItem(2, 39));
                    furnace.setItem(0, take(RAW_COPPER, 11));
                })
                .thenWaitUntil(() -> test.assertValueEqual(furnace.countItem(COPPER_INGOT), 11, "冶炼铜矿"))
                .thenExecute(() -> {
                    store(furnace.removeItem(2, 11));
                    test.assertContainerEmpty(SMELTER);
                    buildPress();
                })
                .thenWaitUntil(() -> count(PRESS.north(), IRON_PLATE.get(), 1))
                .thenExecute(() -> firstPlateTick = test.getTick())
                .thenWaitUntil(() -> count(PRESS.north(), IRON_PLATE.get(), 8))
                .thenExecute(() -> {
                    test.assertValueEqual(test.getTick() - firstPlateTick, 7 * 50L, "普通压机出板间隔");
                    store(barrel(PRESS.north()).removeItem(0, 8));
                    test.setTime(14_000);
                    buildInfuser(OUTDOOR, Direction.EAST);
                    feed(OUTDOOR.east(), IRON_PLATE.get(), 4);
                })
                .thenWaitUntil(() -> count(OUTDOOR.west(), MOON_STEEL.get(), 4))
                .thenExecute(this::expand)
                .thenWaitUntil(() -> count(PRESS.north(), IRON_PLATE.get(), 1))
                .thenExecute(() -> firstPlateTick = test.getTick())
                .thenWaitUntil(() -> count(PRESS.north(), IRON_PLATE.get(), 24))
                .thenExecute(() -> {
                    test.assertValueEqual(test.getTick() - firstPlateTick, 23 * 25L, "升级压机出板间隔");
                    store(barrel(PRESS.north()).removeItem(0, 24));
                    feed(ALLOY.south(), IRON_PLATE.get(), 4);
                    feed(ALLOY.above(), COAL, 1);
                })
                .thenWaitUntil(() -> count(ALLOY.north(), STEEL_PLATE.get(), 4))
                .thenExecute(this::buildLoop)
                .thenWaitUntil(() -> test.assertContainerEmpty(OUTDOOR.east()))
                .thenExecute(() -> {
                    test.assertBlockProperty(OUTDOOR, MoonInfuserBlock.CHARGE, 0);
                    test.setTime(1_000);
                })
                .thenWaitUntil(() -> count(INDOOR.west(), CHARGED_MOON_CELL.get(), 2))
                .thenExecute(() -> {
                    test.assertBlockProperty(INDOOR, MoonInfuserBlock.CHARGE, 0);
                    feed(INDOOR.south(), IRON_PLATE.get(), 17);
                })
                .thenWaitUntil(() -> count(INDOOR.north(), MOON_STEEL.get(), 16))
                .thenExecuteAfter(80, () -> {
                    count(INDOOR.north(), MOON_STEEL.get(), 16);
                    count(INDOOR.south(), IRON_PLATE.get(), 1);
                    count(OUTDOOR.east(), MOON_CELL.get(), 2);
                    test.assertBlockProperty(INDOOR, MoonInfuserBlock.CHARGE, 0);
                    test.assertContainerEmpty(INDOOR.west());
                    test.assertContainerEmpty(INDOOR.east());
                    store(barrel(INDOOR.south()).removeItem(0, 1));
                    test.setTime(14_000);
                })
                .thenWaitUntil(() -> count(INDOOR.west(), CHARGED_MOON_CELL.get(), 2))
                .thenExecute(() -> {
                    test.assertContainerEmpty(OUTDOOR.east());
                    test.assertContainerEmpty(OUTDOOR.west());
                    test.assertValueEqual(stock.countItem(IRON_PLATE.get()), 2, "剩一张备用及一张缺能退回的铁板");
                    test.assertValueEqual(stock.countItem(STEEL_PLATE.get()), 1, "剩余钢板");
                    test.assertValueEqual(stock.countItem(MOON_DRIVE.get()), 2, "四件驱动器安装两件");
                    test.assertValueEqual(stock.countItem(MOON_STEEL.get()), 1, "首批魔钢扣除三次改造和合成");
                    test.assertTrue(test.getTick() >= 50 * 200, "不得跳过原版冶炼时间");
                    test.assertItemEntityNotPresent(MOON_CELL.get());
                    test.assertItemEntityNotPresent(CHARGED_MOON_CELL.get());
                    test.setTime(originalTime);
                });
        optionalMachines(route, furnace);
    }

    /// 主线结算后才补充原料，复用已有压机、合金炉和旧库存，不计入 39 铁的起步成本。
    private void optionalMachines(GameTestSequence route, FurnaceBlockEntity furnace) {
        route.thenExecute(() -> {
                    test.assertContainerEmpty(SMELTER);
                    furnace.setItem(0, new ItemStack(RAW_IRON, 2));
                    furnace.setItem(1, new ItemStack(COAL));
                    store(new ItemStack(RAW_COPPER, 5));
                    store(new ItemStack(OAK_PLANKS, 2));
                    store(new ItemStack(COAL));
                })
                .thenWaitUntil(() -> test.assertValueEqual(furnace.countItem(IRON_INGOT), 2, "扩建用铁"))
                .thenExecute(() -> {
                    store(furnace.removeItem(2, 2));
                    furnace.setItem(0, take(RAW_COPPER, 5));
                    feed(PRESS.south(4), IRON_INGOT, 2);
                })
                .thenWaitUntil(() -> count(PRESS.north(), IRON_PLATE.get(), 2))
                .thenExecute(() -> {
                    store(barrel(PRESS.north()).removeItem(0, 2));
                    feed(ALLOY.south(), IRON_PLATE.get(), 4);
                    feed(ALLOY.above(), COAL, 1);
                })
                .thenWaitUntil(() -> count(ALLOY.north(), STEEL_PLATE.get(), 4))
                .thenWaitUntil(() -> test.assertValueEqual(furnace.countItem(COPPER_INGOT), 5, "扩建用铜"))
                .thenExecute(() -> {
                    store(furnace.removeItem(2, 5));
                    store(barrel(ALLOY.north()).removeItem(0, 4));
                    store(barrel(INDOOR.north()).removeItem(0, 1));
                    var steel = STEEL_PLATE.get();
                    var chute = CHUTE.get();
                    var moon = MOON_STEEL.get();
                    craft(chute, 4, 3, COPPER_INGOT, AIR, COPPER_INGOT, OAK_PLANKS, AIR, OAK_PLANKS,
                            COPPER_INGOT, AIR, COPPER_INGOT);
                    craft(MECHANICAL_LIFT.get(), 2, 3, chute, steel, chute, AIR, SHAFT.get(), AIR);
                    craft(MOON_RESONATOR.get(), 1, 3, steel, MOON_DRIVE.get(), steel, moon, SHAFT.get(),
                            moon, steel, COPPER_INGOT, steel);
                    count(INDOOR.north(), moon, 15);
                    test.assertValueEqual(stock.countItem(chute.asItem()), 2, "提升机用掉两个滑道");
                    test.assertValueEqual(stock.countItem(MOON_DRIVE.get()), 1, "谐振器用掉一件驱动器");
                    test.assertValueEqual(stock.countItem(steel), 0, "扩建设备共消耗五张钢板");
                })
                .thenSucceed();
    }

    private void buildPress() {
        var shaft = SHAFT.get();
        for (int i = 0; i < 2; i++) craft(shaft, 4, 3, IRON_INGOT, COPPER_INGOT, IRON_INGOT);
        craft(BELT.get(), 6, 3, OAK_PLANKS, OAK_PLANKS, OAK_PLANKS, shaft, COPPER_INGOT, shaft);
        craft(WATER_WHEEL.get(), 1, 3, OAK_PLANKS, OAK_PLANKS, OAK_PLANKS,
                OAK_PLANKS, shaft, OAK_PLANKS, OAK_PLANKS, OAK_PLANKS, OAK_PLANKS);
        craft(MECHANICAL_PRESS.get(), 1, 3, IRON_INGOT, IRON_INGOT, IRON_INGOT,
                COPPER_INGOT, shaft, COPPER_INGOT, COBBLESTONE, COBBLESTONE, COBBLESTONE);

        for (BlockPos pos : new BlockPos[]{PRESS.north(), PRESS.south(), PRESS.south(4),
                ALLOY.north(), ALLOY.south(), ALLOY.above(), OUTDOOR.east(), OUTDOOR.west(),
                INDOOR.north(), INDOOR.south(), INDOOR.east(), INDOOR.west()}) test.setBlock(pos, Blocks.BARREL);
        place(PRESS, MECHANICAL_PRESS.get(), Direction.SOUTH, Direction.UP);
        place(PRESS.east(), shaft, Direction.EAST, Direction.EAST);
        BlockPos wheel = PRESS.east(2);
        place(wheel, WATER_WHEEL.get(), Direction.EAST, Direction.EAST);
        for (int i = 1; i <= 2; i++) {
            test.setBlock(wheel.north(i).below(), Blocks.STONE);
            test.setBlock(wheel.north(i).east(), Blocks.STONE);
            test.setBlock(wheel.north(i).west(), Blocks.STONE);
            place(PRESS.south(i + 1), BELT.get(), Direction.NORTH, Direction.UP);
        }
        test.setBlock(wheel.north(3), Blocks.STONE);
        test.setBlock(wheel.north(2), Blocks.WATER);
        feed(PRESS.south(4), IRON_INGOT, 8);
    }

    private void expand() {
        store(barrel(OUTDOOR.west()).removeItem(0, 4));
        install(PRESS, MOON_STEEL.get());
        test.assertBlockProperty(PRESS, MechanicalPressBlock.UPGRADED, true);
        craft(ALLOY_FURNACE.get(), 1, 3, IRON_PLATE.get(), MOON_STEEL.get(), IRON_PLATE.get(),
                COPPER_INGOT, FURNACE, COPPER_INGOT, COBBLESTONE, COBBLESTONE, COBBLESTONE);
        place(ALLOY, ALLOY_FURNACE.get(), Direction.SOUTH, Direction.UP);
        feed(PRESS.south(4), IRON_INGOT, 24);
    }

    private void buildInfuser(BlockPos pos, Direction look) {
        craft(MOON_INFUSER.get(), 1, 3, AIR, AMETHYST_SHARD, AIR, IRON_PLATE.get(), BARREL,
                IRON_PLATE.get(), COBBLESTONE, COBBLESTONE, COBBLESTONE);
        place(pos, MOON_INFUSER.get(), look, Direction.UP);
    }

    private void buildLoop() {
        store(barrel(ALLOY.north()).removeItem(0, 4));
        test.assertContainerEmpty(ALLOY.above());
        test.assertContainerEmpty(ALLOY.south());
        craft(MOON_DRIVE.get(), 4, 2, AIR, COPPER_INGOT, MOON_STEEL.get(), STEEL_PLATE.get(), AIR, COPPER_INGOT);
        craft(MOON_CELL.get(), 2, 3, AIR, COPPER_INGOT, AIR, STEEL_PLATE.get(), AMETHYST_SHARD,
                STEEL_PLATE.get(), AIR, COPPER_INGOT, AIR);
        test.setBlock(INDOOR.above(), Blocks.STONE);
        buildInfuser(INDOOR, Direction.SOUTH);
        for (int i = 1; i <= 2; i++) {
            var feedBelt = INDOOR.west().north(i);
            place(feedBelt, BELT.get(), Direction.SOUTH, Direction.UP);
            install(feedBelt, MOON_DRIVE.get());
            test.assertBlockProperty(feedBelt, TransportBlock.UPGRADED, true);
            place(INDOOR.east().north(i), BELT.get(), Direction.NORTH, Direction.UP);
        }
        feed(OUTDOOR.east(), MOON_CELL.get(), 2);
    }

    private void craft(ItemLike result, int amount, int width, ItemLike... pattern) {
        var inputs = Arrays.stream(pattern).map(item -> item == AIR ? ItemStack.EMPTY : take(item, 1)).toList();
        var grid = CraftingInput.of(width, inputs.size() / width, inputs);
        var match = test.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, grid, test.getLevel());
        test.assertTrue(match.isPresent(), "没有匹配配方：" + result.asItem());
        var made = match.orElseThrow().value().assemble(grid);
        test.assertTrue(made.is(result.asItem()), "配方产物不符：" + result.asItem());
        test.assertValueEqual(made.getCount(), amount, "配方产量：" + result.asItem());
        store(made);
    }

    private void place(BlockPos pos, Block block, Direction look, Direction face) {
        var stack = take(block, 1);
        var world = test.absolutePos(pos);
        if (face == Direction.UP) test.setBlock(pos.below(), Blocks.STONE);
        var support = world.relative(face.getOpposite());
        var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(face, 0.5), face, support, false);
        player.snapTo(Vec3.atBottomCenterOf(world.relative(look.getOpposite(), 2)), look.toYRot(), 25);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        ((BlockItem) stack.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit));
        test.assertBlockPresent(block, pos);
        test.assertTrue(stack.isEmpty(), "生存放置应消耗设备：" + block);
    }

    private void install(BlockPos pos, ItemLike item) {
        var stack = take(item, 1);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(pos.south())), 180, 30);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        test.useBlock(pos, player);
        test.assertTrue(stack.isEmpty(), "生存改造应消耗材料：" + item);
    }

    private void store(ItemStack stack) {
        test.assertTrue(stock.addItem(stack).isEmpty(), "备料库存已满");
    }

    private ItemStack take(ItemLike item, int count) {
        var taken = stock.removeItemType(item.asItem(), count);
        test.assertValueEqual(taken.getCount(), count, "缺少材料：" + item.asItem());
        return taken;
    }

    private BarrelBlockEntity barrel(BlockPos pos) {
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private void feed(BlockPos pos, ItemLike item, int count) {
        test.assertContainerEmpty(pos);
        barrel(pos).setItem(0, take(item, count));
    }

    private void count(BlockPos pos, ItemLike item, int count) {
        test.assertValueEqual(barrel(pos).countItem(item.asItem()), count, item + " @ " + pos);
    }
}
