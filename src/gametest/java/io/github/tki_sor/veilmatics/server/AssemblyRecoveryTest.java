package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Exercise real empty shells and paid work through exactly the rule
/// used by the grouped recovery planner. No save tags or mock inventory.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class AssemblyRecoveryTest {
    private static final Identifier RACKS = id("fitting_stow_shelves");
    private static final Identifier BED = id("fitting_stow_cell");
    private static final Identifier RETURN = id("fitting_stow_receipt");

    private AssemblyRecoveryTest() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(RACKS, AssemblyRecoveryTest::shelves);
            registry.register(BED, AssemblyRecoveryTest::cell);
            registry.register(RETURN, AssemblyRecoveryTest::refund);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        for (var test : List.of(RACKS, BED, RETURN)) {
            var data = new TestData<>(event.registerEnvironment(test), id("workshop_test"), 120, 0, true);
            event.registerTest(test, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, test), data));
        }
    }

    private static boolean permit(GameTestHelper test, BlockPos here, BlockPos... rest) {
        var level = test.getLevel();
        var pos = test.absolutePos(here);
        var state = level.getBlockState(pos);
        var group = new java.util.HashSet<BlockPos>();
        group.add(pos);
        for (var other : rest) group.add(test.absolutePos(other));
        var rules = new AssemblyModules();
        return rules.matches(state) && rules.removable(new ModuleRule.Source(level, pos, state,
                MachinePorts.resolve(level, pos, state), group::contains));
    }

    private static void shelves(GameTestHelper test) {
        var foot = new BlockPos(4, 2, 4);
        var low = foot.above();
        var top = low.above();
        test.setBlock(foot, STACKER.get());
        test.setBlock(low, PALLET_RACK.get());
        test.setBlock(top, PALLET_RACK.get());
        test.assertTrue(permit(test, foot, low, top) && permit(test, low, foot, top) && permit(test, top, low, foot),
                "Unloaded stack and both empty racks");
        test.assertFalse(permit(test, foot) || permit(test, low, foot) || permit(test, low, top) || permit(test, top),
                "No partial tower");
        var rack = test.getBlockEntity(top, PalletRackEntity.class);
        rack.setItem(0, new ItemStack(Items.COPPER_INGOT));
        test.assertFalse(permit(test, top, low, foot), "Every occupied tier is protected");
        rack.clearContent();
        test.setBlock(top.above(2), CRANE_RAIL.get());
        test.assertFalse(permit(test, top, low, foot), "External crane destination");
        test.setBlock(top.above(2), Blocks.AIR);
        var crate = foot.east(3);
        test.setBlock(crate, WORKS_CRATE.get());
        test.assertTrue(permit(test, crate), "Plain empty industrial shell");
        var box = (Container) test.getLevel().getBlockEntity(test.absolutePos(crate));
        box.setItem(box.getContainerSize() - 1, new ItemStack(Items.STICK));
        test.assertFalse(permit(test, crate), "Last slot is not empty");
        box.clearContent();
        test.setBlock(crate.above(), ROPEWAY_STATION.get());
        test.assertFalse(permit(test, crate), "External ropeway destination");

        var tray = foot.west(3);
        test.setBlock(tray, TRANSFER_TRAY.get());
        test.assertTrue(permit(test, tray), "Unloaded transfer tray");
        test.setBlock(tray.above(2), CRANE_RAIL.get());
        test.assertFalse(permit(test, tray), "An empty hook can be on the way to this tray");
        test.assertTrue(permit(test, tray, tray.above(2)), "Whole idle berth is included");

        var station = foot.south(3);
        test.setBlock(station, WEIGH_PAN.get());
        var pan = test.getBlockEntity(station, WeighPanEntity.class);
        test.assertTrue(permit(test, station), "A free pan can be lifted");
        pan.setItem(0, new ItemStack(Items.STICK));
        test.assertFalse(permit(test, station), "Do not spill a pan");
        pan.clearContent();
        test.assertTrue(pan.setLimit(3) && !permit(test, station), "Preserve the operator's end stop");
        test.assertTrue(pan.setLimit(WeighPanEntity.DEFAULT) && permit(test, station), "Reset and empty");
        test.setBlock(station.above(2), CRANE_RAIL.get());
        test.assertFalse(permit(test, station), "Do not unseat an active crane berth");
        test.succeed();
    }

    private static ModuleService.Quote recover(ModuleSession session, FakePlayer actor, long ticket, int confirmation) {
        actor.tickCount += 3;
        var ask = new ModuleService.Ask(actor.tickCount, ticket, ModuleService.Job.RECOVER, confirmation);
        return java.util.Objects.requireNonNull(session.service(actor, ask));
    }

    /// Buy the rotated line from an operating template, then sell the
    /// *new* floor back. A part can arrive while the operator is reading
    /// the offer. That must cancel the entire order, including its cables.
    private static void refund(GameTestHelper test) {
        var level = test.getLevel();
        var original = test.absolutePos(new BlockPos(3, 2, 5));
        var turned = test.absolutePos(new BlockPos(9, 2, 5));
        var player = new FakePlayer(level, new GameProfile(java.util.UUID.randomUUID(), "fitters"));
        var bag = player.getInventory();
        player.setPos(Vec3.atBottomCenterOf(original.east().south()));
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        FittingWing.place(level, original, 2);
        var drawing = ModuleDrawing.capture(player, original.offset(-1, -1, -3), original.offset(2, 0, 3));
        int slot = 9;
        for (var need : drawing.bill) bag.setItem(slot++, new ItemStack(need.item(), need.count()));
        player.setPos(Vec3.atBottomCenterOf(turned.east().south()));
        var first = turned.offset(-3, -1, -1);
        var last = turned.offset(3, 0, 2);
        var placement = new ModulePlacement(player, drawing, turned.offset(3, -1, -1), Rotation.CLOCKWISE_90);
        test.assertValueEqual(placement.issue, ModuleIssue.CLEAR, "Room for the turned cell");
        placement.build();
        test.assertTrue(bag.isEmpty(), "Pay the actual bill");
        var session = new ModuleSession();
        player.tickCount += 5;
        var survey = session.handle(player, new ModuleNet.Request(1, ModuleNet.Action.CAPTURE.ordinal(),
                0, 0, 0, first, last));
        test.assertValueEqual(survey.issue(), ModuleIssue.CLEAR, "Locate the copy, not the source");
        var ticket = survey.ticket();
        var initial = recover(session, player, ticket, 0);
        test.assertValueEqual(initial.result(), ModuleService.Result.READY, "Ready at " + initial.problem());
        var bed = (LocatorTableEntity) level.getBlockEntity(turned);
        test.assertTrue(bed.receive(level, EAST, -1, new ItemStack(IRON_PLATE.get()), true) >= 0, "Plate arrives");
        var denied = recover(session, player, ticket, initial.serial());
        test.assertTrue(denied.result() == ModuleService.Result.BUSY && denied.problem().equals(turned)
                && bag.isEmpty() && bed.countItem(IRON_PLATE.get()) == 1
                && ModuleDrawing.capture(player, first, last).parts.size() == 13,
                "Arrival invalidates all 13 refunds");
        int index = 0;
        while (index < bed.getContainerSize() && bed.getItem(index).isEmpty()) index++;
        test.assertTrue(index < bed.getContainerSize() && bed.removeItem(index, 1).is(IRON_PLATE.get()),
                "Operator collects plate");
        var again = recover(session, player, ticket, 0);
        test.assertValueEqual(again.result(), ModuleService.Result.READY, "Prepare a new offer");
        var receipt = recover(session, player, ticket, again.serial());
        test.assertTrue(receipt.result() == ModuleService.Result.DONE && receipt.count() == 13,
                "Whole group leaves together: " + receipt.result());
        for (var p : BlockPos.betweenClosed(first, last))
            test.assertTrue(level.isEmptyBlock(p), "Cleared at " + p);
        test.assertValueEqual(recover(session, player, ticket, again.serial()).result(),
                ModuleService.Result.REDRAW, "Cannot collect a second time");
        for (var row : drawing.bill) test.assertValueEqual(bag.countItem(row.item()), row.count(),
                "Exact shelf price for " + row.item());
        var source = (Container) level.getBlockEntity(original.north(3));
        test.assertTrue(source != null && source.countItem(Items.COPPER_INGOT) == 4
                && bag.countItem(Items.COPPER_INGOT) == 0, "Source stock stays on the first line");
        test.succeed();
    }

    private static void cell(GameTestHelper test) {
        var locator = new BlockPos(6, 2, 5);
        var table = locator.east();
        FittingWing.place(test.getLevel(), test.absolutePos(locator), 0);
        test.assertTrue(permit(test, locator, table) && permit(test, table, locator),
                "Ready pair with a real empty transfer-tray recipe");
        test.assertFalse(permit(test, locator) || permit(test, table), "Do not cut either direction of this link");
        test.assertTrue(permit(test, locator.west()), "Idle gripper");
        var feeder = new BlockPos(3, 2, 3);
        var wheel = feeder.west();
        test.setBlock(feeder, DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING, EAST));
        test.setBlock(wheel, STOCK_CAROUSEL.get().defaultBlockState().setValue(StockCarouselBlock.FACING, EAST));
        test.assertFalse(permit(test, wheel) || permit(test, feeder), "Do not split a keyed carousel");
        test.assertTrue(permit(test, wheel, feeder) && permit(test, feeder, wheel), "Recover a resting feed pair");
        var bed = test.getBlockEntity(locator, LocatorTableEntity.class);
        test.assertTrue(bed.receive(test.getLevel(), SOUTH, -1, new ItemStack(IRON_PLATE.get()), true) >= 0,
                "Fit a real plate");
        test.assertFalse(permit(test, locator, table), "Do not lose a partly supplied recipe");
        test.assertValueEqual(bed.countItem(IRON_PLATE.get()), 1, "Quoting does not move the plate");
        test.succeed();
    }
}
