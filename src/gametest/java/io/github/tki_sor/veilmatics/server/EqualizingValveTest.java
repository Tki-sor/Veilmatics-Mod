package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.WATER;
import static io.github.tki_sor.veilmatics.server.EqualizingValveBlock.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class EqualizingValveTest {
    private static final Identifier KEY = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "hydraulic_tank_link");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(KEY, EqualizingValveTest::install));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var test = new TestData<>(event.registerEnvironment(KEY), template, 60, 0, true);
        event.registerTest(KEY, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, KEY), test));
    }

    private static ProcessBuffer tank(GameTestHelper t, BlockPos pos, Direction mouth, int courses, int amount) {
        var level = t.getLevel();
        var state = SURGE_TANK.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var ports = MachinePorts.resolve(level, pos, state);
        if (ports.side(WATER) != mouth)
            t.assertTrue(ports.with(WATER, mouth).write(level, pos, state), "assign water inlet");
        for (int i = 1; i <= courses; i++)
            level.setBlockAndUpdate(pos.above(i), RISER_GLASS.get().defaultBlockState());
        var cell = ProcessBuffer.get(level, pos, false);
        fill(t, cell, amount);
        return cell;
    }

    private static void fill(GameTestHelper t, ProcessBuffer cell, int change) {
        var port = cell.handler(null, true);
        var water = FluidResource.of(Fluids.WATER);
        try (var tx = Transaction.openRoot()) {
            int actual = change > 0 ? port.insert(0, water, change, tx) : -port.extract(0, water, -change, tx);
            t.assertValueEqual(actual, change, "manual change");
            tx.commit();
        }
    }

    private static void pipe(ServerLevel level, Set<BlockPos> planned) {
        for (var at : planned) level.setBlockAndUpdate(at,
                FluidPipeBlock.connections(level, at, FLUID_PIPE.get().defaultBlockState(), planned));
    }

    private static Mode stroke(ServerLevel level, BlockPos pos) {
        return EqualizingValveBlock.pulse(level, pos, level.getBlockState(pos));
    }

    private static void install(GameTestHelper t) {
        var level = t.getLevel();
        var a = t.absolutePos(new BlockPos(2, 3, 2));
        var b = a.east(5);
        var left = tank(t, a, DOWN, 2, 24001);
        var right = tank(t, b, DOWN, 1, 12000);
        var gallery = new HashSet<BlockPos>();
        for (int x = 0; x <= 5; x++) gallery.add(a.east(x).below(2));
        gallery.add(a.below());
        gallery.add(b.below());
        pipe(level, gallery);
        var shoe = a.east(2).below();
        var meterPos = shoe.east().below().south();
        var body = EQUALIZING_VALVE.get().defaultBlockState();
        level.setBlockAndUpdate(shoe, body);
        level.setBlockAndUpdate(meterPos, DOSE_METER.get().defaultBlockState().setValue(DoseMeterBlock.FACING, NORTH));
        var meter = (DoseMeter) level.getBlockEntity(meterPos);

        var route = EqualizerRoute.survey(level, shoe, DOWN);
        t.assertTrue(route.joined() && route.span() == 5 && route.drop() == 2 && route.along() == EAST,
                "bottom line dimensions");
        t.assertValueEqual(route.first().pos(), a, "first tank");
        t.assertValueEqual(route.second().pos(), b, "second tank");
        t.assertValueEqual(EqualizerRoute.survey(level, shoe, UP).fault(), EqualizerRoute.Fault.PIPE,
                "nothing to clip to above");
        for (int i = 0; i < 6; i++) EQUALIZING_VALVE.get().readStatus(level, shoe, body);
        t.assertValueEqual(left.stock(level), 24001, "a probe cannot draw water");
        t.assertValueEqual(meter.total(false), 0L, "a probe cannot turn a register");
        t.assertValueEqual(stroke(level, shoe), Mode.EAST, "two bottom sockets");
        t.assertValueEqual(left.stock(level), 23501, "right-hand transfer debit");
        t.assertValueEqual(right.stock(level), 12500, "right-hand transfer credit");
        t.assertValueEqual(meter.total(false), 500L, "count one pipe once");

        level.setBlockAndUpdate(shoe.east(), body);
        var duplicate = EqualizerRoute.survey(level, shoe, DOWN);
        t.assertValueEqual(duplicate.fault(), EqualizerRoute.Fault.DUPLICATE, "duplicate fitting");
        t.assertValueEqual(duplicate.obstruction(), shoe.east(), "point to the other clamp");
        t.assertValueEqual(stroke(level, shoe), Mode.DUPLICATE, "two valves must not double the rate");
        t.assertValueEqual(stroke(level, shoe.east()), Mode.DUPLICATE, "both refuse");
        level.removeBlock(shoe.east(), false);
        level.setBlockAndUpdate(shoe.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        t.assertValueEqual(stroke(level, shoe), Mode.PAUSED, "redstone at valve");
        level.removeBlock(shoe.above(), false);
        level.setBlockAndUpdate(a.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        t.assertValueEqual(stroke(level, shoe), Mode.PAUSED, "redstone at tank");
        level.removeBlock(a.west(), false);
        var cut = b.below();
        level.setBlockAndUpdate(cut, level.getBlockState(cut)
                .setValue(FluidPipeBlock.JOINT, FluidPipeBlock.Joint.SKIP_UP));
        var capped = EqualizerRoute.survey(level, shoe, DOWN);
        t.assertValueEqual(capped.fault(), EqualizerRoute.Fault.RISER, "closed vertical bore");
        t.assertValueEqual(capped.obstruction(), cut, "stop the ruler at the cap");
        t.assertValueEqual(stroke(level, shoe), Mode.UNPAIRED, "capped riser");
        level.removeBlock(cut, false);
        t.assertValueEqual(stroke(level, shoe), Mode.UNPAIRED, "cut pipe");
        t.assertValueEqual(meter.total(false), 500L, "no ghost receipts");
        pipe(level, Set.of(cut));

        for (int i = 0; i < 11; i++) t.assertValueEqual(stroke(level, shoe), Mode.EAST, "lower physical head");
        t.assertValueEqual(stroke(level, shoe), Mode.LEVEL, "odd final millibucket held");
        t.assertValueEqual(left.stock(level), 18001, "different heights: equal mB, not percent");
        t.assertValueEqual(right.stock(level), 18000, "no oscillation");
        fill(t, left, -14000);
        t.assertTrue(ProcessBuffer.adjustValve(level, b, 16), "right-hand reserve");
        for (int i = 0; i < 4; i++) t.assertValueEqual(stroke(level, shoe), Mode.WEST, "reverse stroke");
        t.assertValueEqual(stroke(level, shoe), Mode.LIMIT, "reserve");
        t.assertValueEqual(meter.total(false), 8000L, "count both directions");
        t.assertValueEqual(right.stock(level), 16000, "last course drains first");
        t.assertValueEqual(left.stock(level), 6001, "reverse transfer");
        var shut = body.setValue(MODE, Mode.SHUT);
        level.setBlockAndUpdate(shoe, shut);
        t.assertTrue(ProcessBuffer.adjustValve(level, b, 0), "reopen reserve");
        t.assertValueEqual(stroke(level, shoe), Mode.SHUT, "manual override");
        var rule = new WaterModules();
        t.assertValueEqual(rule.shell(shut).getValue(MODE), Mode.SHUT, "copy the setting");
        t.assertValueEqual(rule.shell(body.setValue(MODE, Mode.WEST)).getValue(MODE), Mode.UNPAIRED,
                "do not copy the indicated direction");
        var turned = rule.rotate(rule.shell(shut.setValue(FACING, NORTH)), Rotation.CLOCKWISE_90);
        t.assertValueEqual(turned.getValue(FACING), EAST, "rotate mounting face");

        var c = a.south(2);
        var d = c.south(3);
        var north = tank(t, c, SOUTH, 0, 8250);
        var south = tank(t, d, NORTH, 0, 2200);
        pipe(level, Set.of(c.south(), c.south(2)));
        var clip = c.south().east();
        level.setBlockAndUpdate(clip, body.setValue(FACING, WEST));
        var sides = EqualizerRoute.survey(level, clip, WEST);
        t.assertTrue(sides.joined() && sides.span() == 3 && sides.drop() == 0 && sides.along() == SOUTH,
                "side line dimensions");
        t.assertValueEqual(stroke(level, clip), Mode.SOUTH, "side socket");
        t.assertValueEqual(stroke(level, clip), Mode.LIMIT, "half-height rim");
        t.assertValueEqual(north.stock(level), 8000, "at the lip");
        t.assertValueEqual(south.stock(level), 2450, "last short stroke");
        fill(t, south, 12500);
        t.assertValueEqual(stroke(level, clip), Mode.NORTH, "reversed side stroke");

        // Reopen in-world and let the ordinary scheduled slot run unaided.
        level.setBlockAndUpdate(shoe, body);
        level.scheduleTick(shoe, EQUALIZING_VALVE.get(), 1);
        t.runAfterDelay(21, () -> {
            long delta = meter.total(false) - 8000;
            t.assertTrue(delta == 1000 || delta == 1500, "one half-bucket per ten ticks");
            t.assertValueEqual(level.getBlockState(shoe).getValue(MODE), Mode.WEST, "live indicator");
            t.assertValueEqual(left.stock(level), (int) (6001 + delta), "left conservation");
            t.assertValueEqual(right.stock(level), (int) (16000 - delta), "right conservation");
            t.assertValueEqual(north.stock(level) + south.stock(level), 22950, "two separate lines");
            t.succeed();
        });
    }
}
