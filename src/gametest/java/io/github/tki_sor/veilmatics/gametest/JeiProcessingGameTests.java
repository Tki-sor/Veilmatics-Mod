package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ROCK_CONDENSER;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SLUICE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;
import static net.minecraft.world.item.Items.BUCKET;
import static net.minecraft.world.item.Items.CHARCOAL;
import static net.minecraft.world.item.Items.COBBLESTONE;
import static net.minecraft.world.item.Items.COPPER_NUGGET;
import static net.minecraft.world.item.Items.IRON_NUGGET;
import static net.minecraft.world.item.Items.RAW_COPPER;
import static net.minecraft.world.item.Items.RAW_COPPER_BLOCK;
import static net.minecraft.world.item.Items.RAW_IRON;
import static net.minecraft.world.item.Items.RAW_IRON_BLOCK;
import static net.minecraft.world.item.Items.STONE;
import static net.minecraft.world.item.Items.WATER_BUCKET;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// 以真实方块与库存验证配方浏览器要解释的原料、产物和环境，不依赖 JEI 加载。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class JeiProcessingGameTests {
    private static final Identifier ROCK = id("condenser_to_sluice_process");
    private static final Identifier LEGACY = id("legacy_sluice_modes");
    private static final Identifier TEMPLATE = id("workshop_test");
    private static final BlockPos CONDENSER = new BlockPos(7, 3, 6);
    private static final BlockPos STEAM = CONDENSER.south(2);
    private static final BlockPos SHARED = CONDENSER.north();
    private static final BlockPos SCREEN = SHARED.below();

    private JeiProcessingGameTests() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ROCK, JeiProcessingGameTests::condenserToSluice);
            registry.register(LEGACY, JeiProcessingGameTests::legacySluice);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        register(event, ROCK, 3600);
        register(event, LEGACY, 1200);
    }

    private static void register(RegisterGameTestsEvent event, Identifier function, int ticks) {
        var data = new TestData<>(event.registerEnvironment(function), TEMPLATE, ticks, 0, true);
        event.registerTest(function, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, function), data));
    }

    private static void condenserToSluice(GameTestHelper t) {
        t.setBlock(STEAM.above(), Blocks.BARREL);
        t.setBlock(STEAM.south(), Blocks.BARREL);
        t.setBlock(STEAM, STEAM_GENERATOR.get());
        t.setBlock(CONDENSER.south(), POWER_CABLE.get());
        t.setBlock(CONDENSER.east(), Blocks.LAVA_CAULDRON);
        waterLane(t, CONDENSER.west(), Direction.WEST);
        t.setBlock(CONDENSER.west(), Blocks.WATER); // 水源本身不是凝岩器要的流水。

        t.setBlock(SHARED, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
        t.setBlock(SCREEN.below(), Blocks.BARREL);
        t.setBlock(SCREEN, SLUICE.get());
        waterLane(t, SCREEN.east(), Direction.EAST);
        t.setBlock(CONDENSER, ROCK_CONDENSER.get());

        var fuel = barrel(t, STEAM.above());
        var water = barrel(t, STEAM.south());
        var shared = barrel(t, SHARED);
        var output = barrel(t, SCREEN.below());
        fuel.setItem(0, new ItemStack(CHARCOAL, 2));
        water.setItem(0, new ItemStack(WATER_BUCKET));
        water.setItem(1, new ItemStack(WATER_BUCKET));
        shared.setItem(0, new ItemStack(CHARCOAL));
        for (int slot = 0; slot < output.getContainerSize(); slot++) {
            output.setItem(slot, new ItemStack(STONE, 64));
        }

        var sample = new ItemStack(COPPER_NUGGET);
        var level = t.getLevel();
        var screen = t.absolutePos(SCREEN);
        var player = t.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(screen.getX() + .5, screen.getY(), screen.getZ() + 1.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, sample);
        var hit = new BlockHitResult(Vec3.atCenterOf(screen), Direction.SOUTH, screen, false);
        var result = t.getBlockState(SCREEN).useItemOn(sample, level, player, InteractionHand.MAIN_HAND, hit);
        t.assertTrue(result.consumesAction() && SluiceBlock.usesTopInput(t.getBlockState(SCREEN)),
                "普通铜粒切到碎石筛铜");
        t.assertValueEqual(sample.getCount(), 1, "配置样品没有消耗");

        long[] clearedAt = {0};
        t.startSequence()
                .thenExecuteAfter(90, () -> {
                    t.assertTrue(t.getBlockState(CONDENSER.west()).getFluidState().isSource(), "第一遍确实是水源");
                    t.assertValueEqual(shared.countItem(COBBLESTONE), 0, "凝岩器不接受水源");
                    t.assertValueEqual(fuel.countItem(CHARCOAL), 2, "介质不符时没耗燃料");
                    t.assertValueEqual(water.countItem(WATER_BUCKET), 2, "介质不符时没用水");
                    t.setBlock(CONDENSER.west(), Blocks.AIR);
                })
                .thenWaitUntil(() -> t.assertValueEqual(shared.countItem(COBBLESTONE), 4, "首脉冲出四件圆石"))
                .thenWaitUntil(() -> t.assertValueEqual(shared.countItem(COBBLESTONE), 64, "十六次真实出货共六十四件"))
                .thenExecute(() -> {
                    t.assertValueEqual(fuel.countItem(CHARCOAL), 0, "两份燃料各供八个脉冲");
                    t.assertValueEqual(water.countItem(WATER_BUCKET), 0, "两份锅炉水已用");
                    t.assertValueEqual(water.countItem(BUCKET), 2, "锅炉的原水槽各退一只空桶");
                    t.assertBlockProperty(STEAM, SteamGeneratorBlock.CHARGE, 0);
                    t.assertTrue(t.getBlockState(CONDENSER.east()).is(Blocks.LAVA_CAULDRON), "熔岩锅不消耗");
                    assertFlow(t, CONDENSER.west());
                    assertFlow(t, SCREEN.east());
                })
                .thenExecuteAfter(90, () -> {
                    t.assertValueEqual(output.countItem(STONE), 64 * output.getContainerSize(), "底桶库存不受卡住批次影响");
                    t.assertValueEqual(output.countItem(RAW_COPPER), 0, "满桶不能出铜");
                    t.assertValueEqual(shared.countItem(COBBLESTONE), 64, "满桶时保留一组圆石");
                    t.assertValueEqual(shared.countItem(CHARCOAL), 1, "满桶时保留木炭");
                    t.assertBlockProperty(SCREEN, SluiceBlock.SECONDS, 0);
                    output.clearContent();
                    clearedAt[0] = t.getTick();
                })
                .thenWaitUntil(() -> t.assertValueEqual(output.countItem(RAW_COPPER), 1, "恢复后底桶出一件粗铜"))
                .thenExecute(() -> {
                    t.assertTrue(t.getTick() - clearedAt[0] >= 19 * 60, "筛洗走满实际进度，不是即时合成");
                    t.assertValueEqual(shared.countItem(COBBLESTONE), 0, "一批扣整组圆石");
                    t.assertValueEqual(shared.countItem(CHARCOAL), 0, "一批扣一件木炭");
                    t.assertValueEqual(output.countItem(COPPER_NUGGET), 0, "筛铜不是普通淘洗的铜粒");
                    t.assertValueEqual(output.countItem(RAW_IRON), 0, "不会切到另一种粗矿");
                    t.assertTrue(t.getBlockState(CONDENSER.east()).is(Blocks.LAVA_CAULDRON), "出货后仍留熔岩锅");
                    assertFlow(t, SCREEN.east());
                })
                .thenSucceed();
    }

    private static void legacySluice(GameTestHelper t) {
        var ordinary = new BlockPos(3, 2, 3);
        var unpack = new BlockPos(9, 2, 8);
        // 两个旧状态只有当时的属性，从原版解析入口读取，不能显式补上筛洗属性。
        t.setBlock(ordinary, oldState(t, "cycle=3,seconds=0,unpack=false"));
        t.setBlock(unpack, oldState(t, "cycle=0,seconds=0,unpack=true"));
        t.assertFalse(SluiceBlock.usesTopInput(t.getBlockState(ordinary)), "旧沉积档仍不需要顶仓");
        t.assertTrue(SluiceBlock.usesTopInput(t.getBlockState(unpack)), "旧解团档仍保留顶仓");
        t.setBlock(ordinary.below(), Blocks.BARREL);
        t.setBlock(unpack.above(), Blocks.BARREL);
        t.setBlock(unpack.below(), Blocks.BARREL);
        waterLane(t, ordinary.west(), Direction.WEST);
        waterLane(t, unpack.east(), Direction.EAST);

        var sediment = barrel(t, ordinary.below());
        var stock = barrel(t, unpack.above());
        var product = barrel(t, unpack.below());
        stock.setItem(0, new ItemStack(RAW_IRON_BLOCK));
        stock.setItem(1, new ItemStack(RAW_COPPER_BLOCK));
        t.startSequence()
                .thenWaitUntil(() -> {
                    t.assertValueEqual(sediment.countItem(COPPER_NUGGET), 1, "旧循环第四粒仍为铜");
                    t.assertValueEqual(product.countItem(RAW_IRON), 9, "旧解团的整铁块出九件粗铁");
                })
                .thenExecute(() -> {
                    t.assertValueEqual(stock.countItem(RAW_IRON_BLOCK), 0, "铁块只用一个");
                    t.assertValueEqual(stock.countItem(RAW_COPPER_BLOCK), 1, "铜块等下一批");
                    t.assertValueEqual(product.countItem(IRON_NUGGET), 0, "解团不会出金属粒");
                })
                .thenWaitUntil(() -> {
                    t.assertValueEqual(sediment.countItem(IRON_NUGGET), 1, "旧循环从铜回到铁");
                    t.assertValueEqual(product.countItem(RAW_COPPER), 9, "第二批整铜块出九件粗铜");
                })
                .thenExecute(() -> {
                    t.assertValueEqual(stock.countItem(RAW_COPPER_BLOCK), 0, "铜块只用一个");
                    t.assertValueEqual(product.countItem(RAW_IRON), 9, "没有重复交付前一批铁");
                    t.assertValueEqual(sediment.countItem(COPPER_NUGGET), 1, "没有重复交付前一批铜粒");
                })
                .thenSucceed();
    }

    private static BlockState oldState(GameTestHelper t, String properties) {
        try {
            var blocks = t.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
            return BlockStateParser.parseForBlock(blocks, Veilmatics.MOD_ID + ":sluice[" + properties + "]", false)
                    .blockState();
        } catch (CommandSyntaxException ex) {
            throw new IllegalStateException("不能读取旧淘洗盘状态", ex);
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper t, BlockPos pos) {
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    /// 侧通道一端留水源，另一端贴机器，围墙使流水不从外部改变场景。
    private static void waterLane(GameTestHelper t, BlockPos target, Direction fromTarget) {
        var source = target.relative(fromTarget);
        var cross = fromTarget.getClockWise();
        for (BlockPos pos : new BlockPos[]{target, source}) {
            t.setBlock(pos.below(), Blocks.STONE);
            t.setBlock(pos.relative(cross), Blocks.STONE);
            t.setBlock(pos.relative(cross.getOpposite()), Blocks.STONE);
        }
        t.setBlock(source.relative(fromTarget), Blocks.STONE);
        t.setBlock(source, Blocks.WATER);
    }

    private static void assertFlow(GameTestHelper t, BlockPos target) {
        var fluid = t.getBlockState(target).getFluidState();
        t.assertTrue(fluid.getType() == Fluids.WATER && !fluid.isSource(), "工位旁仍是流水");
    }
}
