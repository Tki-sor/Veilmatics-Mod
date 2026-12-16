package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.FLUID_PIPE;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PipeFitting;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The same seat selection feeds terrain baking and independently placed brackets.
/// Exercise the real neighbour updates, not an ideal list of connected positions.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PipeFittingGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "hydraulic_clamp_phase");

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, PipeFittingGameTests::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var site = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var data = new TestData<>(event.registerEnvironment(TEST), site, 40, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void place(GameTestHelper t, BlockPos at) {
        t.setBlock(at, FluidPipeBlock.connections(t.getLevel(), t.absolutePos(at),
                FLUID_PIPE.get().defaultBlockState(), Set.of()));
    }

    private static void check(GameTestHelper t) {
        line(t, new BlockPos(12, 1, 4), Direction.WEST, Direction.NORTH, 13);
        line(t, new BlockPos(5, 1, 0), Direction.SOUTH, Direction.EAST, 11);
        line(t, new BlockPos(5, 0, 5), Direction.UP, Direction.EAST, 5);
        t.succeed();
    }

    private static void line(GameTestHelper t, BlockPos origin, Direction axis, Direction side, int length) {
        int baseline = 0;
        for (int i = 0; i < length; i++) {
            var at = origin.relative(axis, i);
            var pos = t.absolutePos(at);
            int coordinate = axis.getAxis().choose(pos.getX(), pos.getY(), pos.getZ());
            if (i >= 2 && i < length - 2 && Math.floorMod(coordinate, 4) == 2) baseline |= 1 << i;
            place(t, at);
        }
        if (length >= 11) t.assertTrue(baseline != 0, "长管必须有独立卡箍");
        t.assertValueEqual(bands(t, origin, axis, length), baseline, "卡箍按世界坐标定位 " + axis);
        for (int i = 0; i < length; i++) {
            var at = origin.relative(axis, i);
            var branch = at.relative(side);
            place(t, branch);
            // The new sleeve displaces a band only at that joint and its neighbours.
            int here = 1 << i;
            int sleeve = here | here >>> 1 | here << 1;
            t.assertValueEqual(bands(t, origin, axis, length), baseline & ~sleeve, "加支路 " + at);
            t.setBlock(branch, Blocks.AIR);
            t.assertValueEqual(bands(t, origin, axis, length), baseline, "移除支路 " + at);
            t.setBlock(at, Blocks.AIR);
            int ends = sleeve | here >>> 2 | here << 2;
            t.assertValueEqual(bands(t, origin, axis, length), baseline & ~ends, "断开或缩短 " + at);
            place(t, at);
            t.assertValueEqual(bands(t, origin, axis, length), baseline, "复接或加长 " + at);
        }
        for (int i = 0; i < length; i++) t.setBlock(origin.relative(axis, i), Blocks.AIR);
    }

    private static int bands(GameTestHelper t, BlockPos origin, Direction axis, int length) {
        int result = 0;
        var level = t.getLevel();
        for (int i = 0; i < length; i++) {
            var pos = t.absolutePos(origin.relative(axis, i));
            if (PipeFitting.metal(level, pos, level.getBlockState(pos)) == PipeFitting.BAND) result |= 1 << i;
        }
        return result;
    }
}
