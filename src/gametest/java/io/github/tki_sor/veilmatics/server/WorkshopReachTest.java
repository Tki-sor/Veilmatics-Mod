package io.github.tki_sor.veilmatics.server;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import java.util.List;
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
public final class WorkshopReachTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_reach");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private WorkshopReachTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, WorkshopReachTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper test) {
        for (var attribute : List.of(Attributes.BLOCK_INTERACTION_RANGE, Attributes.ENTITY_INTERACTION_RANGE)) {
            var range = new AttributeInstance(attribute, ignored -> {});
            double base = range.getBaseValue();
            var other = new AttributeModifier(Identifier.parse("example:other"), 2, AttributeModifier.Operation.ADD_VALUE);
            range.addPermanentModifier(other);
            for (int cycle = 0; cycle < 2; cycle++) {
                WorkshopReach.update(range, true);
                WorkshopReach.update(range, true);
                if (range.getValue() != base + 3 || range.getPermanentModifiers().size() != 1)
                    throw new AssertionError("重复切换不叠加，额外一格不写入存档");
                WorkshopReach.update(range, false);
                WorkshopReach.update(range, false);
                if (range.getValue() != base + 2 || !range.hasModifier(other.id()))
                    throw new AssertionError("退出保留其他模组加成");
            }
        }
        compass(test);
        test.succeed();
    }

    private static void compass(GameTestHelper test) {
        var level = test.getLevel();
        var first = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "wright-1"));
        var second = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "wright-2"));
        var kit = ContentRegistry.RIVER_PUMP_ITEM.get();
        test.assertTrue(kit instanceof WorkshopBlockItem, "简单机箱采用建造轴");
        test.assertTrue(ContentRegistry.BELT_ITEM.get() instanceof TransportBlock.BeltItem, "带面仍走独立铺带协议");
        var cell = test.absolutePos(new BlockPos(2, 2, 2));
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(cell), Direction.UP, cell.below(), false);
        level.setBlockAndUpdate(cell.below(), Blocks.STONE.defaultBlockState());
        first.snapTo(Vec3.atBottomCenterOf(cell.south(2)), 0, 45);
        WorkshopReach.apply(second, Direction.WEST);
        for (int i = -128; i <= 127; i++) {
            var mode = WorkshopReach.Mode.decode((byte) i);
            int expected = i >= 1 && i <= 4 ? i : 0;
            test.assertTrue(mode.encode() == expected, "协议只接受四个水平朝向，其他值退回原版");
        }
        for (var camera : Direction.Plane.HORIZONTAL) {
            var mode = new WorkshopReach.Mode(camera);
            WorkshopReach.apply(first, WorkshopReach.Mode.decode(mode.encode()).bearing());
            for (var walk : Direction.Plane.HORIZONTAL) {
                first.setYRot(walk.toYRot());
                var stack = kit.getDefaultInstance();
                first.setItemInHand(InteractionHand.MAIN_HAND, stack);
                var click = new BlockPlaceContext(first, InteractionHand.MAIN_HAND, stack, hit);
                var preview = kit.updatePlacementContext(click);
                test.assertTrue(preview != null && preview.getHorizontalDirection() == camera
                        && preview.getClickedPos().equals(cell) && preview.getClickedFace() == Direction.UP,
                        "走路只改人朝向，不改钉轴、命中面和格子");
                kit.place(click);
                var placed = level.getBlockState(cell);
                test.assertTrue(placed.is(ContentRegistry.RIVER_PUMP.get())
                                && placed.getValue(RiverPumpBlock.FACING) == camera.getOpposite(),
                        "服务端落机跟随建造预览，未取玩家朝向");
                test.assertTrue(stack.isEmpty() && first.getDirection() == walk, "实际扣费一次，朝向未被写回玩家");
                level.removeBlock(cell, false);
            }
        }
        WorkshopReach.apply(first, null);
        test.assertTrue(WorkshopReach.bearing(first) == null && WorkshopReach.bearing(second) == Direction.WEST,
                "离开 2.5D 恢复玩家自身朝向，不影响其他人的建造轴");
        var normal = new BlockPlaceContext(first, InteractionHand.MAIN_HAND, kit.getDefaultInstance(), hit);
        test.assertTrue(kit.updatePlacementContext(normal) == normal, "原版模式保留完整放置上下文");
        WorkshopReach.apply(second, null);
    }
}
