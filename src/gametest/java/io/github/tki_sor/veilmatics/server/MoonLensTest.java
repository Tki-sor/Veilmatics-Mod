package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MoonLensTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "moon_lens");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private MoonLensTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, MoonLensTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), Level.OVERWORLD, TEMPLATE, 100,
                5, true, Rotation.NONE, false, 1, 1, true, 0);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    /// Two indoor infusers share a single yard aperture. A clock between
    /// their real work steps must not mint a second dose of moonlight.
    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var source = new BlockPos(6, 2, 4);
        var left = source.west(4).below();
        var right = source.east(4).below();
        var lens = MOON_LENS.get().defaultBlockState();
        var machine = MOON_INFUSER.get().defaultBlockState();
        for (var base : new BlockPos[]{left, right}) {
            test.setBlock(base.above(2), Blocks.STONE);
            test.setBlock(base, machine);
        }
        test.setBlock(left.above(), lens.setValue(MoonLensBlock.FACING, Direction.EAST));
        test.setBlock(right.above(), lens.setValue(MoonLensBlock.FACING, Direction.WEST));
        test.setBlock(source, lens.setValue(MoonLensBlock.FACING, Direction.WEST));
        long initial = level.getOverworldClockTime();
        try {
            test.setTime(13_000);
            test.setBlock(source.west(1), Blocks.TINTED_GLASS);
            test.tickBlock(left);
            test.assertBlockProperty(left, MoonInfuserBlock.CHARGE, 0);
            test.setBlock(source.west(1), Blocks.GLASS_PANE);
            test.setBlock(source.above(), Blocks.STONE);
            test.tickBlock(left);
            test.assertBlockProperty(left, MoonInfuserBlock.CHARGE, 0);
            test.setBlock(source.above(), Blocks.AIR);
            test.setTime(23_000);
            test.tickBlock(left);
            test.assertBlockProperty(left, MoonInfuserBlock.CHARGE, 0);
            test.setTime(13_000);
            test.setBlock(source.west(2), Blocks.STAINED_GLASS.purple());
            test.tickBlock(right);
            test.tickBlock(left);
            test.assertBlockProperty(left, MoonInfuserBlock.CHARGE, 1);
            test.assertBlockProperty(right, MoonInfuserBlock.CHARGE, 0);
            test.setBlock(source.south(), Blocks.REDSTONE_BLOCK);
            test.tickBlock(right);
            test.assertBlockProperty(right, MoonInfuserBlock.CHARGE, 0);
            test.setBlock(source.above(), Blocks.STONE);
        } finally {
            test.setTime(initial);
        }
        test.runAfterDelay(11, () -> {
            long old = level.getOverworldClockTime();
            try {
                test.setTime(22_999);
                test.setBlock(source.above(), Blocks.AIR);
                test.setBlock(source.east(1), Blocks.GLASS);
                test.tickBlock(right);
                test.tickBlock(left);
                test.assertBlockProperty(right, MoonInfuserBlock.CHARGE, 1);
                test.assertBlockProperty(left, MoonInfuserBlock.CHARGE, 1);
            } finally {
                test.setTime(old);
            }
            test.setBlock(source.above(), Blocks.STONE);
        });
        test.runAfterDelay(22, () -> {
            long old = level.getOverworldClockTime();
            var east = source.above(2);
            var bend = source.west();
            var mirror = PRISM_MIRROR.get().defaultBlockState();
            try {
                test.setTime(16_000);
                test.setBlock(east, lens.setValue(MoonLensBlock.FACING, Direction.WEST));
                test.setBlock(bend, mirror.setValue(PrismMirrorBlock.FOLD, PrismMirrorBlock.Turn.UP_WEST));
                var turn = PrismMirrorBlock.align(level, test.absolutePos(bend.above(2)));
                test.assertTrue(turn != null && turn.exit(Direction.EAST) == Direction.DOWN, "two resolved lunar ports");
                test.setBlock(bend.above(2), mirror.setValue(PrismMirrorBlock.FOLD, turn));
                test.setBlock(bend.above(), Blocks.TINTED_GLASS);
                test.tickBlock(left);
                test.assertBlockProperty(left, MoonInfuserBlock.CHARGE, 1);
                test.setBlock(bend.above(), Blocks.GLASS);
                test.tickBlock(left);
                test.assertBlockProperty(left, MoonInfuserBlock.CHARGE, 2);
                test.assertBlockProperty(right, MoonInfuserBlock.CHARGE, 1);
            } finally {
                test.setTime(old);
            }
            test.succeed();
        });
    }
}
