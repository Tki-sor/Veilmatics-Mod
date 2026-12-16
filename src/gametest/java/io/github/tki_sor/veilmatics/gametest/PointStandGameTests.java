package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.block.state.properties.RailShape;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.tki_sor.veilmatics.server.PointStandBlock;
import io.github.tki_sor.veilmatics.server.PointStandEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Real redstone selects vanilla corner shapes. Never move the wagon
/// after it enters the track, nor set the route of the actual junction.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PointStandGameTests {
    private static final BlockPos FROG = new BlockPos(5, 2, 5);
    private PointStandGameTests() {}
    private static Identifier id(Direction heading) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "shuttle_points_" + heading.getSerializedName());
    }

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            for (var heading : Direction.Plane.HORIZONTAL) registry.register(id(heading), t -> yard(t, heading));
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var heading : Direction.Plane.HORIZONTAL) {
            var id = id(heading);
            var data = new TestData<>(event.registerEnvironment(id), template, 360, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void adjust(GameTestHelper t, FakePlayer player, BlockPos where, boolean sample) {
        var pos = t.absolutePos(where);
        player.setPos(Vec3.atBottomCenterOf(pos.above()));
        player.setShiftKeyDown(sample);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, t.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        t.assertTrue(result.consumesAction(), "空手扳道 " + where + " sample=" + sample + " → " + result);
    }

    private static void yard(GameTestHelper t, Direction stem) {
        var stand = FROG.relative(stem.getOpposite());
        for (var heading : new Direction[]{stem, stem.getClockWise(), stem.getCounterClockWise()}) {
            var line = heading.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
            for (int i = 1; i <= 3; i++) {
                var p = FROG.relative(heading, i);
                t.setBlock(p.below(), Blocks.STONE);
                t.setBlock(p, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, line));
            }
            t.setBlock(FROG.relative(heading, 4), Blocks.STONE);
        }
        t.setBlock(FROG.below(), Blocks.STONE);
        t.setBlock(FROG, Blocks.RAIL);
        t.setBlock(stand, POINT_STAND.get().defaultBlockState().setValue(PointStandBlock.FACING, stem));
        var worker = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "signalman"));
        t.runAfterDelay(10, () -> passage(t, worker, stand, stem, 0));
    }

    private static void passage(GameTestHelper t, FakePlayer worker, BlockPos stand, Direction stem, int lap) {
        var cyan = stem.getCounterClockWise();
        var amber = stem.getClockWise();
        Direction from = lap == 1 ? cyan : lap == 3 ? amber : stem;
        Direction to = switch (lap) {
            case 1, 3 -> stem;
            case 0, 4, 6, 8 -> cyan;
            default -> amber;
        };
        var points = t.getBlockEntity(stand, PointStandEntity.class);
        if (lap == 2) {
            worker.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COPPER_INGOT));
            adjust(t, worker, stand, true);
        }
        if (lap == 6 || lap == 8) adjust(t, worker, stand, false);
        if (lap == 8) t.setBlock(stand.relative(stem.getOpposite()), Blocks.REDSTONE_BLOCK);
        if (lap == 9) t.setBlock(stand.relative(stem.getOpposite()), Blocks.AIR);
        var cart = new MinecartChest(EntityTypes.CHEST_MINECART, t.getLevel());
        if (lap == 5) cart.setContainerLootTable(BuiltInLootTables.ABANDONED_MINESHAFT);
        else if (lap == 0 || lap == 2 || lap == 4)
            cart.setItem(0, new ItemStack(lap == 4 ? Items.COPPER_INGOT : Items.IRON_INGOT, 8));
        cart.setPos(Vec3.atBottomCenterOf(t.absolutePos(FROG.relative(from, 3))).add(0, .08, 0));
        t.assertTrue(t.getLevel().addFreshEntity(cart), "车次 " + lap);
        cart.setDeltaMovement(-.36 * from.getStepX(), 0, -.36 * from.getStepZ());
        t.runAfterDelay(28, () -> {
            var aim = t.absolutePos(FROG.relative(to, 3));
            t.assertTrue(cart.position().distanceToSqr(Vec3.atBottomCenterOf(aim)) < .9,
                    "车次 " + lap + " " + from + " → " + to + " " + cart.position() + " ≠ " + aim
                            + " / " + t.getBlockState(FROG) + " / " + points.readout().getString());
            if (lap == 5) t.assertTrue(cart.getContainerLootTable() == BuiltInLootTables.ABANDONED_MINESHAFT,
                    "未生成战利品");
            cart.discard();
            if (lap < 9) passage(t, worker, stand, stem, lap + 1);
            else t.succeed();
        });
    }
}
