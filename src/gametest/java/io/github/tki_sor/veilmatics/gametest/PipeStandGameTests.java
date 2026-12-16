package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.FLUID_PIPE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.PIPE_STAND;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.PIPE_STAND_ITEM;
import static io.github.tki_sor.veilmatics.server.PipeStandBlock.FACING;
import static io.github.tki_sor.veilmatics.server.PipeStandBlock.SEAT;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PipeStandBlock.Seat;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PipeStandGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "pipe_stand_snap");

    private PipeStandGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, PipeStandGameTests::snap));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST),
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test"), 40, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static BlockState aim(GameTestHelper test, BlockPos anchor, Direction normal) {
        var pos = test.absolutePos(anchor);
        var point = Vec3.atCenterOf(pos).relative(normal, .5);
        var context = new BlockPlaceContext(test.getLevel(), null, InteractionHand.MAIN_HAND,
                PIPE_STAND_ITEM.get().getDefaultInstance(), new BlockHitResult(point, normal, pos, false));
        return PIPE_STAND.get().getStateForPlacement(context);
    }

    private static void pipe(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, FluidPipeBlock.connections(test.getLevel(), test.absolutePos(pos),
                FLUID_PIPE.get().defaultBlockState(), Set.of()));
    }

    private static void snap(GameTestHelper test) {
        var level = test.getLevel();
        var anchor = new BlockPos(4, 2, 5);
        var center = anchor.east((2 - test.absolutePos(anchor).getX()) & 3);
        var below = center.below();
        var at = test.absolutePos(center);
        pipe(test, center);
        var untouched = test.getBlockState(center);
        for (var side : Direction.values()) {
            var target = center.relative(side);
            var post = aim(test, center, side);
            var grip = post.getCollisionShape(level, test.absolutePos(target));
            var axis = side.getAxis();
            test.assertTrue(!post.hasBlockEntity() && post.getValue(SEAT) == Seat.FITTING
                    && post.getValue(FACING) == side.getOpposite(), "托架朝管，立柱朝外：" + side);
            test.assertTrue(grip.min(axis) == 0 && grip.max(axis) == 1, "卡座不侵入旁格：" + side);
            test.assertTrue(grip.bounds().getXsize() <= 1 && grip.bounds().getZsize() <= 1, "占地一格");
            test.assertTrue(post.rotate(level, at, Rotation.CLOCKWISE_90).getValue(FACING)
                    == Rotation.CLOCKWISE_90.rotate(side.getOpposite()), "托架随结构旋转");
            test.setBlock(target, post);
            test.assertTrue(test.getBlockState(center) == untouched, "托架不能改变水管接头");
            if (axis != Direction.Axis.Y) test.assertTrue(aim(test, target, side).getValue(FACING) == side.getOpposite(),
                    "背向连续放置保留柱向");
            test.setBlock(target, Blocks.AIR);
        }
        test.setBlock(below.below(), Blocks.STONE);
        test.setBlock(below, Blocks.WATER);
        var upright = aim(test, below.below(), Direction.UP);
        test.assertTrue(upright.getValue(FACING) == Direction.UP && upright.getValue(SEAT) == Seat.FITTING,
                "从地面向上安装");
        test.assertTrue(upright.getFluidState().is(Fluids.WATER) && upright.getFluidState().isSource(),
                "水下安装保留水源");
        test.setBlock(below, upright.setValue(BlockStateProperties.WATERLOGGED, false));
        pipe(test, center.east());
        test.assertBlockProperty(below, SEAT, Seat.CAP);
        pipe(test, center.west());
        test.assertBlockProperty(below, SEAT, Seat.SPAN);
        pipe(test, center.east(2));
        pipe(test, center.west(2));
        test.runAtTickTime(3, () -> {
            test.assertBlockProperty(below, SEAT, Seat.BAND);
            test.assertTrue(test.getBlockState(below.west()).isAir(), "不自动生成柱子");
            test.setBlock(center.west(2), Blocks.AIR);
        });
        test.runAtTickTime(6, () -> {
            test.assertBlockProperty(below, SEAT, Seat.SPAN);
            pipe(test, center.west(2));
        });
        test.runAtTickTime(9, () -> {
            test.assertBlockProperty(below, SEAT, Seat.BAND);
            pipe(test, center.south());
            test.assertBlockProperty(below, SEAT, Seat.FITTING);
            test.setBlock(center, Blocks.AIR);
            test.assertBlockProperty(below, SEAT, Seat.NONE);
            pipe(test, center);
            test.assertBlockProperty(below, SEAT, Seat.FITTING);
            var manifold = test.getBlockState(center);
            test.setBlock(below, Blocks.AIR);
            test.assertTrue(test.getBlockState(center) == manifold, "拆托架时三通保持原接线");
            test.succeed();
        });
    }
}
