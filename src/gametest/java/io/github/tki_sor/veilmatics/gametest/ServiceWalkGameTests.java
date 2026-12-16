package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import io.github.tki_sor.veilmatics.server.WorkLampBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ServiceWalkGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "service_walk");

    private ServiceWalkGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, ServiceWalkGameTests::span));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST),
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test"), 40, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void span(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos platform = new BlockPos(2, 1, 2);
        BlockPos absolute = test.absolutePos(platform);
        var grate = ContentRegistry.SERVICE_DECK.get().defaultBlockState();
        var rotated = grate.rotate(level, absolute, Rotation.CLOCKWISE_90);
        test.assertTrue(rotated.getValue(ServiceDeckBlock.AXIS) == Direction.Axis.X, "栈桥按四分之一圈转向");
        test.setBlock(platform, rotated);
        var plate = rotated.getCollisionShape(level, absolute);
        test.assertTrue(plate.min(Direction.Axis.Y) == 13.0 / 16 && plate.max(Direction.Axis.Y) == 1, "甲板与整格地板齐平");
        test.assertTrue(rotated.propagatesSkylightDown(), "干燥格栅透光");
        var wet = grate.setValue(BlockStateProperties.WATERLOGGED, true);
        test.assertTrue(wet.getFluidState().is(Fluids.WATER) && wet.getFluidState().isSource(), "水下保留水源");
        for (Direction face : Direction.values()) {
            boolean joined = face.getAxis().isHorizontal();
            test.assertTrue(grate.skipRendering(wet, face) == joined, "干湿同向格栅共用端面：" + face);
            test.assertTrue(!rotated.skipRendering(grate, face), "转角格栅须保留下缘：" + face);
            test.assertTrue(!grate.skipRendering(Blocks.AIR.defaultBlockState(), face), "断口应露出工字梁：" + face);
        }
        test.setBlock(platform.east(), grate);
        test.setBlock(platform.west(), grate);
        BlockPos edge = platform.above();
        var rail = ContentRegistry.GUARD_RAIL.get();
        test.setBlock(edge, rail);
        test.setBlock(edge.west(), rail);
        test.setBlock(edge.east(), rail);
        test.assertBlockProperty(edge, BlockStateProperties.WEST, true);
        test.assertBlockProperty(edge, BlockStateProperties.EAST, true);
        test.assertBlockProperty(edge, BlockStateProperties.NORTH, false);
        test.assertTrue(level.getBlockState(absolute.above()).getCollisionShape(level, absolute.above())
                .max(Direction.Axis.Y) > 1, "护栏阻挡平地跳越");
        test.setBlock(edge.east(), Blocks.AIR);
        test.assertBlockProperty(edge, BlockStateProperties.EAST, false);
        test.assertBlockProperty(edge, BlockStateProperties.WEST, true);

        BlockPos lamp = new BlockPos(4, 2, 4);
        for (Direction facing : Direction.values()) {
            var state = ContentRegistry.WORK_LAMP.get().defaultBlockState().setValue(WorkLampBlock.FACING, facing);
            test.setBlock(lamp, state);
            var shape = state.getShape(level, test.absolutePos(lamp));
            var axis = facing.getAxis();
            boolean positive = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            test.assertTrue(positive ? shape.min(axis) == 0 && shape.max(axis) < 1
                    : shape.min(axis) > 0 && shape.max(axis) == 1, "检修灯支座必须贴墙：" + facing);
            test.assertTrue(!state.hasBlockEntity(), "灯具无需方块实体");
            test.assertTrue(state.getLightEmission(level, test.absolutePos(lamp)) == 14, "灯光亮度");
            test.setBlock(lamp.west(), Blocks.REDSTONE_BLOCK);
            test.assertBlockProperty(lamp, WorkLampBlock.LIT, false);
            test.assertTrue(level.getBlockState(test.absolutePos(lamp)).getLightEmission(level, test.absolutePos(lamp)) == 0,
                    "遮光叶片合拢");
            test.setBlock(lamp.west(), Blocks.AIR);
            test.assertBlockProperty(lamp, WorkLampBlock.LIT, true);
        }
        test.succeed();
    }
}
