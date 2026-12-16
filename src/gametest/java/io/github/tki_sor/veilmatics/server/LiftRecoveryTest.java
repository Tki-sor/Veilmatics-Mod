package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class LiftRecoveryTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "module_lift_recovery");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(TEST, LiftRecoveryTest::checks));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(TEST);
        var room = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var test = new TestData<>(env, room, 60, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), test));
    }

    private static boolean allowed(GameTestHelper t, BlockPos p, Set<BlockPos> selected) {
        var origin = t.absolutePos(p);
        var src = new ModuleRule.Source(t.getLevel(), origin, t.getBlockState(p), null,
                test -> selected.stream().map(t::absolutePos).anyMatch(test::equals));
        return new LiftModules().removable(src);
    }

    private static void checks(GameTestHelper t) {
        // The built-in workshop is five cells high. Keep the sign and its clearance below the lid.
        var motor = new BlockPos(2, 2, 2);
        var rail = motor.east();
        var end = rail.east();
        var sign = rail.above();
        t.setBlock(motor, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, EAST));
        var beam = CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X);
        t.setBlock(rail, beam);
        t.setBlock(end, beam);
        t.setBlock(sign, CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, Direction.Axis.X));
        var all = Set.of(motor, rail, end, sign);
        for (var p : all) t.assertTrue(allowed(t, p, all), "整组停车无账应可回收 " + p);
        t.assertFalse(allowed(t, rail, Set.of(rail, sign, end)), "不得把轨道从车头下抽走");
        t.assertFalse(allowed(t, rail, Set.of(motor, rail, end)), "不得让到站牌自动脱落");
        t.setBlock(end.below(2), Blocks.BARREL);
        t.assertFalse(allowed(t, end, all), "隔一格也能挂接的外仓必须保护");
        t.setBlock(end.below(2), Blocks.AIR);
        var world = t.getLevel();
        var pos = t.absolutePos(motor);
        var registry = world.registryAccess();
        var tag = t.getBlockEntity(motor, BridgeCraneEntity.class).saveWithFullMetadata(registry);
        tag.putInt("credit_j", 1);
        var paid = BlockEntity.loadStatic(pos, t.getBlockState(motor), tag, registry);
        t.assertTrue(paid instanceof BridgeCraneEntity, "带一焦耳待付余额的车头重载");
        world.removeBlockEntity(pos);
        world.setBlockEntity(paid);
        t.assertFalse(allowed(t, motor, all), "即使只有一焦耳也不得抹账");

        var lower = new BlockPos(2, 2, 5);
        var upper = lower.above();
        t.setBlock(lower, MECHANICAL_LIFT.get());
        t.setBlock(upper, MECHANICAL_LIFT.get());
        t.assertTrue(allowed(t, lower, Set.of(lower, upper)), "空升降链整组可收");
        t.assertFalse(allowed(t, lower, Set.of(lower)), "不能切断竖链");

        var west = new BlockPos(2, 2, 8);
        var east = west.east(5);
        var pair = Set.of(west, east);
        var post = ROPEWAY_STATION.get().defaultBlockState();
        t.setBlock(west, post.setValue(RopewayStationBlock.FACING, EAST));
        t.setBlock(east, post.setValue(RopewayStationBlock.FACING, WEST));
        t.assertTrue(allowed(t, west, pair) && allowed(t, east, pair), "未穿索的空站可收");
        var start = t.getBlockEntity(west, RopewayStationEntity.class);
        var finish = t.getBlockEntity(east, RopewayStationEntity.class);
        t.assertTrue(start.link(world, finish) == RopewayStationEntity.State.READY, "试验站应能穿索");
        t.assertFalse(allowed(t, west, pair) || allowed(t, east, pair), "连索时不得关闭任一端");
        t.succeed();
    }
}
