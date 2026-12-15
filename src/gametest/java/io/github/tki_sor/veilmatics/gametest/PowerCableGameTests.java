package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import java.util.List;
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
public final class PowerCableGameTests {
    private static final Identifier RANGE = id("cable_range");
    private static final Identifier SHARED = id("cable_shared");
    private static final Identifier PARALLEL = id("cable_parallel");
    private static final Identifier LIMITS = id("cable_limits");

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(RANGE, PowerCableGameTests::range);
            registry.register(SHARED, PowerCableGameTests::shared);
            registry.register(PARALLEL, PowerCableGameTests::parallel);
            registry.register(LIMITS, PowerCableGameTests::limits);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(RANGE);
        for (var id : List.of(RANGE, SHARED, PARALLEL, LIMITS)) {
            var data = new TestData<>(environment, id("workshop_test"), 100, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void source(GameTestHelper t, BlockPos pos, Direction face, int charge) {
        t.setBlock(pos, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, face).setValue(SteamGeneratorBlock.CHARGE, charge));
    }

    private static boolean cooling(GameTestHelper t, BlockPos pos) {
        return t.getLevel().getBlockTicks().hasScheduledTick(t.absolutePos(pos), POWER_CABLE.get());
    }

    private static void range(GameTestHelper t) {
        var level = t.getLevel();
        var generator = new BlockPos(1, 1, 2);
        source(t, generator, Direction.EAST, 3);
        var bend = generator.east(9);
        for (int i = 1; i <= 9; i++) t.setBlock(generator.east(i), POWER_CABLE.get());
        for (int i = 1; i <= 6; i++) t.setBlock(bend.south(i), POWER_CABLE.get());
        var top = bend.south(6).above();
        t.setBlock(top, POWER_CABLE.get());
        t.setBlock(top.above(), POWER_CABLE.get());
        t.assertFalse(PowerCableBlock.draw(level, t.absolutePos(top.above(2))), "17 段超长");
        t.setBlock(top.above(), Blocks.IRON_BLOCK);
        var load = t.absolutePos(top.above());
        t.assertTrue(PowerCableBlock.canDraw(level, load), "16 段可拐弯并上楼");
        t.assertTrue(PowerCableBlock.canDraw(level, load), "重复查询不占线");
        t.assertFalse(cooling(t, top), "查询不锁线路");
        t.setBlock(bend, Blocks.AIR);
        t.assertFalse(PowerCableBlock.draw(level, load), "拆除转角后不隔空送电");
        t.assertBlockProperty(generator, SteamGeneratorBlock.CHARGE, 3);
        t.setBlock(bend, POWER_CABLE.get());
        t.assertTrue(PowerCableBlock.draw(level, load), "复接恢复");
        t.assertBlockProperty(generator, SteamGeneratorBlock.CHARGE, 2);
        t.assertTrue(cooling(t, generator.east()) && cooling(t, bend) && cooling(t, top), "沿实际路径限流");
        t.succeed();
    }

    private static final BlockPos HUB = new BlockPos(6, 1, 5);

    private static void trunk(GameTestHelper t) {
        source(t, HUB.west(2), Direction.EAST, 1);
        source(t, HUB.east(2), Direction.WEST, 3);
        for (int i = -1; i <= 1; i++) t.setBlock(HUB.east(i), POWER_CABLE.get());
    }

    private static void shared(GameTestHelper t) {
        trunk(t);
        var level = t.getLevel();
        var a = t.absolutePos(HUB.north());
        var b = t.absolutePos(HUB.south());
        long start = level.getGameTime();
        t.assertTrue(PowerCableBlock.canDraw(level, a) && PowerCableBlock.canDraw(level, b), "两个负载均预检通过");
        t.assertTrue(PowerCableBlock.draw(level, a), "先到的负载取电");
        t.assertFalse(PowerCableBlock.draw(level, b), "另一台电源也不能越过已占用的干线");
        t.assertBlockProperty(HUB.west(2), SteamGeneratorBlock.CHARGE, 0);
        t.assertBlockProperty(HUB.east(2), SteamGeneratorBlock.CHARGE, 3);
        t.assertFalse(cooling(t, HUB.east()), "未走过的分支不占用");
        t.startSequence()
                .thenExecuteAfter(9, () -> {
                    t.assertValueEqual(level.getGameTime() - start, 9L, "复核冷却前一刻");
                    t.assertFalse(PowerCableBlock.draw(level, b), "第九刻仍在限流");
                })
                .thenExecuteAfter(1, () -> {
                    t.assertValueEqual(level.getGameTime() - start, 10L, "第十刻恢复线路");
                    t.assertTrue(PowerCableBlock.draw(level, b), "用另一电源交付");
                    t.assertFalse(PowerCableBlock.draw(level, a), "先后交换仍只有一次交付");
                    t.assertBlockProperty(HUB.east(2), SteamGeneratorBlock.CHARGE, 2);
                })
                .thenSucceed();
    }

    private static void parallel(GameTestHelper t) {
        trunk(t);
        for (int side : new int[]{-1, 1}) {
            for (int z = -2; z <= 1; z++) t.setBlock(HUB.offset(side, 0, z), POWER_CABLE.get());
        }
        t.setBlock(HUB.north(2), POWER_CABLE.get());
        var level = t.getLevel();
        var a = t.absolutePos(HUB.north());
        var b = t.absolutePos(HUB.south());
        t.assertTrue(PowerCableBlock.draw(level, a), "第一条通路送电");
        t.assertTrue(cooling(t, HUB), "同距时固定选择经过中心的路径");
        t.assertTrue(PowerCableBlock.draw(level, b), "中心占用后可走并行支路");
        t.assertTrue(cooling(t, HUB.east().south()), "仅另一条支路接手");
        t.assertFalse(PowerCableBlock.draw(level, a), "环路不重复供能");
        t.assertBlockProperty(HUB.west(2), SteamGeneratorBlock.CHARGE, 0);
        t.assertBlockProperty(HUB.east(2), SteamGeneratorBlock.CHARGE, 2);
        t.succeed();
    }

    private static void limits(GameTestHelper t) {
        var level = t.getLevel();
        var load = t.absolutePos(HUB.west(4));
        var remote = load.offset(4096, 0, 4096);
        t.assertFalse(level.isLoaded(remote), "远端区块未加载");
        t.assertFalse(PowerCableBlock.canDraw(level, remote) || PowerCableBlock.draw(level, remote), "未加载负载不取电");
        t.assertFalse(level.isLoaded(remote), "查询与取电均不加载区块");
        var generator = HUB.east(4);
        source(t, generator, Direction.WEST, 2);
        for (int i = -3; i <= 3; i++) t.setBlock(HUB.east(i), POWER_CABLE.get());
        t.assertTrue(PowerCableBlock.canDraw(level, load), "直线能接通");
        for (int x = 2; x <= 9; x++) for (int y = 1; y <= 3; y++) for (int z = 2; z <= 8; z++) {
            if (x != 2 || y != 1 || z != 5) t.setBlock(new BlockPos(x, y, z), POWER_CABLE.get());
        }
        t.assertFalse(PowerCableBlock.draw(level, load), "密集网格达到本次搜索预算后停止");
        t.assertBlockProperty(generator, SteamGeneratorBlock.CHARGE, 2);
        t.succeed();
    }
}
