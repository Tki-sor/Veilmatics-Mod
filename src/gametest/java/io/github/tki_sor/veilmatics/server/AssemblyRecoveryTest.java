package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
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

    private AssemblyRecoveryTest() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(RACKS, AssemblyRecoveryTest::shelves);
            registry.register(BED, AssemblyRecoveryTest::cell);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        for (var test : List.of(RACKS, BED)) {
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
