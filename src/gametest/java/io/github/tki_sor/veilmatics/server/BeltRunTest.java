package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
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
public final class BeltRunTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "belt_order_recheck");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(2, 2, 2);
    private BeltRunTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, BeltRunTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static Step tile(BlockPos p, Direction face, Slope slope) {
        return new Step(p, face, slope, false, false);
    }

    private static boolean place(FakePlayer player, BeltOrder.Run plan, BlockPos p) {
        // Deliberately click the centre with the player's back to the route.
        // No offset encoding, hover hint or screen angle can rescue the test.
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(p), Direction.UP, p.below(), false);
        if (plan != null) BeltOrder.expect(player, plan);
        var hand = InteractionHand.MAIN_HAND;
        return player.getMainHandItem().useOn(new UseOnContext(player, hand, hit)).consumesAction();
    }

    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var a = test.absolutePos(SITE);
        var b = a.east();
        var c = b.east().above();
        var d = c.south();
        var e = d.south().below();
        var f = e.south();
        var g = f.east();
        var bench = g.east();
        var live = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.EAST)
                .setValue(TransportBlock.UPGRADED, true);
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(a, live);
        level.setBlockAndUpdate(bench, press);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "beltsetter"));
        player.setPos(Vec3.atBottomCenterOf(b.north()));
        player.setYRot(Direction.WEST.toYRot());
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BELT_ITEM.get(), 9));
        var steps = List.of(Step.read(a, live, true), tile(b, Direction.EAST, Slope.UP),
                tile(c, Direction.SOUTH, Slope.FLAT), tile(d, Direction.SOUTH, Slope.FLAT),
                tile(e, Direction.SOUTH, Slope.DOWN), tile(f, Direction.EAST, Slope.FLAT),
                tile(g, Direction.EAST, Slope.FLAT));
        for (var s : steps) level.setBlockAndUpdate(s.pos().below(), Blocks.STONE.defaultBlockState());
        BeltSeam.Sockets ports = (p, state, face) -> BeltSeam.socket(MachinePorts.resolve(level, p, state), face);
        int in = BeltSeam.inspect(level, steps.getFirst(), true, ports).stamp();
        int out = BeltSeam.inspect(level, steps.getLast(), false, ports).stamp();
        test.assertValueEqual(out, BeltSeam.IN, "Ends at the press intake");
        var run = new BeltOrder.Run(a, BeltLayout.encode(steps), 1, in, out);
        test.assertTrue(steps.get(1).equals(run.resolve(level, b)), "Read all seven places before the first use");
        // The same bridge footprint can pass above an existing upgraded
        // conveyor, but never through a trolley jaw or an extended drop.
        level.setBlockAndUpdate(c.below(), live);
        test.assertValueEqual(BeltLayout.fit(level, tile(c.below(), Direction.SOUTH, Slope.FLAT)),
                BeltLayout.Fault.CROSSING, "Level crossing would change another belt");
        test.assertTrue(run.resolve(level, b) != null, "The raised deck leaves the lower line alone");
        level.setBlockAndUpdate(c.above(), CRANE_RAIL.get().defaultBlockState());
        test.assertFalse(place(player, run, b), "Under a rail the travelling hook still needs one clear cell");
        level.setBlockAndUpdate(c.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(c.above(2), CRANE_RAIL.get().defaultBlockState());
        test.assertTrue(run.resolve(level, b) != null, "A bare rail two blocks above clears the deck");
        level.setBlockAndUpdate(c.above(3), CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.DROP, 3));
        test.assertFalse(place(player, run, b), "Station drop changed after surveying");
        level.setBlockAndUpdate(c.above(3), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(c.above(2), Blocks.AIR.defaultBlockState());
        test.assertTrue(level.getBlockState(c.below()) == live, "No change to crossing lane or upgrade");
        test.assertFalse(place(player, null, b), "No compass fallback on a lost order");
        test.assertFalse(place(player, run, b.north()), "No retargeting");
        level.setBlockAndUpdate(e.above(), Blocks.GLASS.defaultBlockState());
        test.assertFalse(place(player, run, b), "A later descent lost clearance");
        level.setBlockAndUpdate(e.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(a, live.setValue(TransportBlock.FACING, Direction.WEST));
        test.assertFalse(place(player, run, b), "An existing line turned after preview");
        level.setBlockAndUpdate(a, live);
        var oldPorts = MachinePorts.resolve(level, bench, press);
        test.assertTrue(oldPorts.with(MachinePorts.Role.FEED, Direction.EAST)
                .with(MachinePorts.Role.PRODUCT, Direction.WEST).write(level, bench, press), "Exchange physical press roles");
        test.assertFalse(place(player, run, b), "Route now hits a real output, not an intake");
        // This is the far-first placement order used by the client. Rewiring
        // after that first successful trip must still block the next purchase.
        level.setBlockAndUpdate(g, steps.getLast().state());
        var paid = new java.util.ArrayList<>(steps);
        paid.set(paid.size()-1, Step.read(g, level.getBlockState(g), true));
        test.assertFalse(place(player, new BeltOrder.Run(a, BeltLayout.encode(paid), 1, in, out), b),
                "A paid endpoint never hides a rewired outlet");
        level.setBlockAndUpdate(g, Blocks.AIR.defaultBlockState());
        test.assertTrue(level.isEmptyBlock(b) && player.getMainHandItem().getCount() == 9, "No purchase on stale previews");
        test.assertTrue(oldPorts.write(level, bench, press), "Restore intake");
        test.assertTrue(place(player, run, b), "Correct outlet despite opposing body yaw");
        var placed = level.getBlockState(b);
        test.assertTrue(placed.is(BELT.get()) && TransportBlock.output(placed) == Direction.EAST
                && ConveyorGeometry.slope(placed) == Slope.UP && !placed.getValue(TransportBlock.UPGRADED),
                "Agree on facing, ascent and ordinary speed");
        test.assertTrue(level.getBlockState(a) == live && player.getMainHandItem().getCount() == 8,
                "Original fast belt untouched; one standard belt paid");
        player.setYRot(Direction.NORTH.toYRot());
        var compass = new ItemStack(Items.COMPASS);
        player.setItemInHand(InteractionHand.MAIN_HAND, compass);
        var target = new BlockHitResult(Vec3.atCenterOf(b), Direction.UP, b, false);
        var belt = (TransportBlock.Belt) placed.getBlock();
        test.assertTrue(belt.useItemOn(compass, placed, level, b, player, InteractionHand.MAIN_HAND, target)
                .consumesAction(), "The workshop compass acts on the marked belt, not avatar heading");
        var flipped = level.getBlockState(b);
        test.assertTrue(flipped == TransportBlock.Belt.reversed(placed)
                        && flipped.getValue(TransportBlock.FACING) == Direction.WEST
                        && flipped.getValue(TransportBlock.SLOPE) == Slope.DOWN
                        && level.getBlockState(a) == live,
                "Reverse the ramp in place, not its neighbour");
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), false);
        test.assertFalse(belt.useItemOn(compass, flipped, level, b, player, InteractionHand.MAIN_HAND, target)
                .consumesAction(), "Ordinary first-person compass still needs the matching heading");
        test.assertTrue(level.getBlockState(b) == flipped, "Declined maintenance did not mutate a belt");
        test.succeed();
    }
}
