package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Real selection boundaries, not a hand-authored note or a wet source.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PumpDrawingGameTests {
    private static final Identifier RATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "hydraulic_nameplates");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(RATE, PumpDrawingGameTests::draw));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var data = new TestData<>(event.registerEnvironment(RATE), template, 100, 0, true);
        event.registerTest(RATE, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, RATE), data));
    }

    private static void draw(GameTestHelper t) {
        var level = t.getLevel();
        BlockPos p = t.absolutePos(new BlockPos(4, 1, 4));
        var user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "pump-drawing"));
        user.setPos(Vec3.atBottomCenterOf(p.above()));
        WorkshopReach.apply(user, NORTH);
        try {
            for (var side : Direction.Plane.HORIZONTAL) {
                var dry = RIVER_PUMP.get().defaultBlockState().setValue(RiverPumpBlock.FACING, SOUTH);
                level.setBlockAndUpdate(p, dry);
                var ports = MachinePorts.resolve(level, p, dry)
                        .with(MachinePorts.Role.SHAFT, side).with(POWER, side.getOpposite());
                t.assertTrue(ports.write(level, p, dry), "custom pump " + side);
                var axis = side.getAxis();
                var shaft = p.relative(side);
                var wheel = p.relative(side, 2);
                var feed = p.relative(side.getOpposite());
                level.setBlockAndUpdate(shaft, SHAFT.get().defaultBlockState().setValue(AXIS, axis));
                level.setBlockAndUpdate(wheel, WATER_WHEEL.get().defaultBlockState().setValue(AXIS, axis));
                level.setBlockAndUpdate(feed, POWER_CABLE.get().defaultBlockState());
                check(t, user, p, shaft, 1000, 0, "wheel beyond selection");
                check(t, user, p, wheel, 0, 0, "wheel only");
                check(t, user, feed, wheel, 1000, 0, "standby cable included");
                Direction out = side.getCounterClockWise();
                level.setBlockAndUpdate(wheel, WATER_WHEEL.get().defaultBlockState().setValue(AXIS, out.getAxis()));
                check(t, user, p, wheel, 1000, 0, "misaligned wheel");
                level.setBlockAndUpdate(wheel, SHAFT_ELBOW.get().defaultBlockState()
                        .setValue(ShaftElbowBlock.FACING, side.getOpposite()));
                level.setBlockAndUpdate(wheel.relative(out), SHAFT.get().defaultBlockState()
                        .setValue(AXIS, out.getAxis()));
                var last = wheel.relative(out, 2);
                level.setBlockAndUpdate(last, WATER_WHEEL.get().defaultBlockState().setValue(AXIS, out.getAxis()));
                check(t, user, p, last, 0, 0, "one elbow, both shafts");
                for (var at : new BlockPos[]{last, wheel.relative(out), wheel, shaft, feed, p})
                    level.removeBlock(at, false);
            }
            level.setBlockAndUpdate(p, HEAD_RUNNER.get().defaultBlockState());
            int[] gears = {500, 1000, 2000};
            for (var gear : RelayGear.values()) {
                var relay = RELAY_PUMP.get().defaultBlockState().setValue(RelayPumpBlock.GEAR, gear.ordinal());
                level.setBlockAndUpdate(p.east(), relay);
                check(t, user, p, p.east(), gears[gear.ordinal()], 1000, "dry runner and " + gear);
            }
        } finally {
            WorkshopReach.apply(user, null);
        }
        t.succeed();
    }

    private static void check(GameTestHelper t, FakePlayer user, BlockPos from, BlockPos to,
                              int load, int available, String label) {
        var plan = ModuleDrawing.capture(user, from, to);
        String measured = " draw=" + plan.drawWatts + ", supply=" + plan.supplyWatts;
        t.assertTrue(plan.drawWatts == load && plan.supplyWatts == available && plan.rated.isEmpty(),
                label + measured);
        for (var part : plan.parts) {
            for (var turn : Rotation.values()) {
                var shape = part.rule().rotate(part.shape(), turn);
                int watts = ModuleDemand.read(shape, part.note()).watts();
                if (shape.is(RIVER_PUMP.get()) || shape.is(RELAY_PUMP.get()))
                    t.assertTrue(watts == load, label + " rotated " + turn);
                if (shape.is(HEAD_RUNNER.get())) t.assertTrue(watts == -available, label + " recovered " + turn);
            }
        }
    }

    private PumpDrawingGameTests() {}
}
