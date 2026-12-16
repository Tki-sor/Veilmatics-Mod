package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Rotation.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CellExpansionTest {
    private static final Identifier EXPAND = id("fitting_replicate");
    private static final Identifier ADJUST = id("fitting_adjust");
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(EXPAND, CellExpansionTest::replicate);
            r.register(ADJUST, CellExpansionTest::adjust);
        });
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(EXPAND);
        for (var key : List.of(EXPAND, ADJUST)) {
            var test = new TestData<>(env, id("workshop_test"), 240, 0, true);
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key), test));
        }
    }

    private static FakePlayer worker(GameTestHelper t, BlockPos near) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "millwright"));
        player.setPos(Vec3.atBottomCenterOf(near));
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        t.assertFalse(player.hasInfiniteMaterials(), "Real material payment required");
        return player;
    }

    private static void supply(FakePlayer player, ModuleDrawing plan) {
        int index = 9;
        for (var need : plan.bill) player.getInventory().setItem(index++, new ItemStack(need.item(), need.count()));
    }

    private static Container bin(GameTestHelper t, BlockPos p) {
        return (Container)t.getLevel().getBlockEntity(p);
    }

    private static void feed(GameTestHelper t, BlockPos p, net.minecraft.core.Direction facing, int joules) {
        var level = t.getLevel();
        var state = POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing).setValue(PowerAccumulatorBlock.CHARGE, 1);
        level.setBlock(p, state, Block.UPDATE_ALL);
        t.assertTrue(EnergyBuffer.storeJ(level, p, state, joules), "Charge the independent feed");
    }

    private static int left(GameTestHelper t, BlockPos p) {
        var level = t.getLevel();
        return EnergyBuffer.storedJ(level, p, level.getBlockState(p));
    }

    /// Copy an operating cell with real stock on its feeds and half a set
    /// paid on the locating table. No transfer deck overhead is in the box.
    private static void replicate(GameTestHelper t) {
        var world = t.getLevel();
        var src = t.absolutePos(new BlockPos(3, 2, 5));
        var dst = t.absolutePos(new BlockPos(9, 2, 5));
        var player = worker(t, src.south(2).east(2));
        FittingWing.place(world, src, 2);
        world.setBlock(src.above(2), CRANE_RAIL.get().defaultBlockState(), Block.UPDATE_ALL);
        var original = (LocatorTableEntity)bin(t, src);
        for (var part : List.of(IRON_PLATE.get(), IRON_PLATE.get(), Items.COPPER_INGOT,
                Items.COPPER_INGOT, SHAFT_ITEM.get()))
            t.assertTrue(original.receive(world, SOUTH, -1, new ItemStack(part), true) >= 0, "Live jig part " + part);
        feed(t, src.west(2).below(), EAST, 500);
        var seq = t.startSequence();
        seq.thenExecuteAfter(24, () -> {
            t.assertValueEqual(original.charge(), 500, "Source has paid one clamping step");
            var offset = new BlockPos(-1, -1, -3);
            var drawing = ModuleDrawing.capture(player, src.offset(offset), src.offset(2, 0, 3));
            t.assertValueEqual(drawing.parts.size(), 13, "Three machines, three bins, four belts, three cables");
            t.assertValueEqual(drawing.rated.getOrDefault(Item.getId(TRANSFER_TRAY_ITEM.get()), -1).intValue(), 120000,
                    "One mould, not two products or a standalone table");
            t.assertValueEqual(drawing.drawWatts, 2400, "Two 1 kW stations and one 400 W arm");
            t.assertValueEqual(drawing.supplyWatts, 0, "No battery or generator carried");

            var forecast = ModuleForecast.evaluate(world, drawing);
            t.assertValueEqual(forecast.size(), 1, "One constrained production line");
            var line = forecast.getFirst();
            t.assertValueEqual(line.itemId(), Item.getId(TRANSFER_TRAY_ITEM.get()), "Measured die output");
            t.assertValueEqual(line.ratedMilli(), 120_000, "Nameplate remains distinct");
            t.assertValueEqual(line.ceilingMilli(), 84_000, "One 60/min arm and two unrestricted 75/min crate feeds");
            t.assertValueEqual(line.materialId(), 0, "Do not infer a filter from live bin contents");
            t.assertTrue(drawing.parts.get(line.terminal()).shape().is(JIG_TABLE.get()), "Terminal table");
            t.assertTrue(drawing.parts.get(line.limiting()).shape().is(PICKER_ARM.get()), "Slowest contributor");

            var pin = dst.offset(offset.rotate(CLOCKWISE_90));
            player.setPos(Vec3.atBottomCenterOf(dst.south(2).west(1)));
            var quote = new ModulePlacement(player, drawing, pin, CLOCKWISE_90);
            t.assertValueEqual(quote.issue, ModuleIssue.STOCK, "Cannot build for free");
            t.assertValueEqual(quote.stock.missing, 13, "Do not invoice the source cargo");
            supply(player, drawing);
            // A new chest under the empty sweep is not consent to withdraw from it.
            world.setBlock(dst.north(2), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
            var danger = new ModulePlacement(player, drawing, pin, CLOCKWISE_90);
            t.assertValueEqual(danger.issue, ModuleIssue.CROSSED, "Protect a new pickup at the drawing edge");
            world.setBlock(dst.north(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            var build = new ModulePlacement(player, drawing, pin, CLOCKWISE_90);
            t.assertValueEqual(build.issue, ModuleIssue.CLEAR, "Paid empty survey");
            build.build();
            t.assertTrue(player.getInventory().isEmpty(), "Pay once per real machine");
            var jig = (JigTableEntity)bin(t, dst.south());
            var bed = (LocatorTableEntity)bin(t, dst);
            var arm = (PickerArmEntity)world.getBlockEntity(dst.north());
            t.assertTrue(LocatorTableEntity.aheadOf(world, jig) == bed, "Rotate both mating faces");
            var fitting = MachinePorts.resolve(world, dst, world.getBlockState(dst));
            t.assertTrue(fitting.side(FEED) == NORTH && fitting.side(REAGENT) == EAST && fitting.side(MEDIUM) == WEST
                    && fitting.side(PRODUCT) == SOUTH && fitting.side(POWER) == DOWN, "Rotate independent supply sockets");
            t.assertTrue(jig.product() == TRANSFER_TRAY_ITEM.get() && arm.pattern() == IRON_PLATE.get(),
                    "Retain product, pocket layout and gripper sample");
            t.assertTrue(arm.output() == 0 && bed.isEmpty() && jig.isEmpty() && bed.charge() + jig.charge() == 0,
                    "Empty hand, fixtures and motors");
            t.assertTrue(world.isEmptyBlock(dst.above(2)) && bin(t, dst.east(3)).isEmpty()
                    && bin(t, dst.west(3)).isEmpty() && bin(t, dst.south(2)).isEmpty(), "No overhead or stock cloned");
        });
        seq.thenExecuteAfter(35, () -> {
            t.assertTrue(bin(t, dst).isEmpty(), "Copied belts carry no loose parts");
            world.setBlock(dst.north(2), BELT.get().defaultBlockState()
                    .setValue(TransportBlock.FACING, SOUTH), Block.UPDATE_ALL);
            world.setBlock(dst.north(3), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
            bin(t, dst.north(3)).setItem(0, new ItemStack(IRON_PLATE.get(), 2));
            bin(t, dst.east(3)).setItem(0, new ItemStack(Items.COPPER_INGOT, 2));
            bin(t, dst.west(3)).setItem(0, new ItemStack(SHAFT_ITEM.get()));
            feed(t, dst.north(2).below(), SOUTH, 4000);
        });
        // Reconcile the two counters against the single real destination at its
        // first receipt. A set crossing the locator is work, never a sale.
        int[] peak = {0, 0};
        boolean[] handedOff = {false};
        for (int tick = 0; tick < 150; tick++) seq.thenExecuteAfter(1, () -> {
            var locator = ModuleBench.read(world, dst);
            var press = ModuleBench.read(world, dst.south());
            peak[0] = Math.max(peak[0], locator.watts());
            peak[1] = Math.max(peak[1], press.watts());
            t.assertValueEqual(locator.items(), 0, "Locating does not deliver an extra set");
            if (!handedOff[0]) {
                int delivered = bin(t, dst.south(2)).countItem(TRANSFER_TRAY_ITEM.get());
                t.assertValueEqual(press.items(), delivered, "Meter follows actual receipts, not the slide");
                if (delivered > 0) {
                    t.assertValueEqual(press.batches(), 1, "One stamping");
                    t.assertValueEqual(press.itemId(), Item.getId(TRANSFER_TRAY_ITEM.get()), "Right product on the meter");
                    handedOff[0] = true;
                }
            }
        });
        seq.thenExecute(() -> {
            t.assertValueEqual(peak[0], 1000, "Locator peak W");
            t.assertValueEqual(peak[1], 1000, "Finishing peak W");
            t.assertValueEqual(bin(t, dst.south(2)).countItem(TRANSFER_TRAY_ITEM.get()), 2, "One paid set exits south");
            t.assertValueEqual(left(t, dst.north(2).below()), 1200, "Only the new supply pays both steps and the arm");
            t.assertTrue(original.charge() == 500 && original.countItem(IRON_PLATE.get()) == 2,
                    "Source still owns both the original charge and the original set");
        }).thenSucceed();
    }

    /// A second feeder takes the quoted slot mid-swing. The gripper must
    /// re-aim with the part in hand, then release exactly once without
    /// charging a third stroke.
    private static void adjust(GameTestHelper t) {
        var world = t.getLevel();
        var pos = t.absolutePos(new BlockPos(6, 2, 5));
        FittingWing.place(world, pos, 0);
        feed(t, pos.west(2).below(), EAST, 4000);
        world.setBlock(pos.west(2), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
        bin(t, pos.west(2)).setItem(0, new ItemStack(IRON_PLATE.get()));
        var arm = (PickerArmEntity)world.getBlockEntity(pos.west());
        var bed = (LocatorTableEntity)bin(t, pos);
        int[] events = { -1, -1, -1 };
        var seq = t.startSequence();
        for (int tick = 0; tick < 84; tick++) {
            int time = tick;
            seq.thenExecuteAfter(1, () -> {
                if (events[0] < 0 && arm.output() == 8) {
                    events[0] = time;
                    t.assertTrue(bed.receive(world, WEST, -1, new ItemStack(IRON_PLATE.get()), true) >= 0,
                            "A second feed claims the first empty pocket");
                }
                if (events[1] < 0 && arm.phase() == PickerArmEntity.Phase.AIM && arm.output() == 8) {
                    events[1] = time;
                    t.assertTrue(!arm.from().equals(arm.to()) && bed.countItem(IRON_PLATE.get()) == 1, "Adjust while closed");
                }
                if (events[2] < 0 && arm.phase() == PickerArmEntity.Phase.SENT) events[2] = time;
            });
        }
        seq.thenExecute(() -> {
            t.assertTrue(events[0] >= 0 && events[1] > events[0] && events[2] >= events[1] + PickerArmEntity.HALF / 2,
                    "Ordered pickup, retarget, release " + java.util.Arrays.toString(events));
            t.assertTrue(arm.output() != 8 && bed.countItem(IRON_PLATE.get()) == 2, "Two actual incoming plates");
            t.assertValueEqual(left(t, pos.west(2).below()), 4000 - 2 * PickerArmEntity.STROKE_J, "No double charge");
        }).thenSucceed();
    }
}
