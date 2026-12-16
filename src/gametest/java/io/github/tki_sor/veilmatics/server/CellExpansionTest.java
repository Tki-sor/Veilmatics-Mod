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
    private static final Identifier ROTOR = id("fitting_rotor");
    private static final Identifier ALTERNATES = id("fitting_alternates");
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(EXPAND, CellExpansionTest::replicate);
            r.register(ADJUST, CellExpansionTest::adjust);
            r.register(ROTOR, CellExpansionTest::rotor);
            r.register(ALTERNATES, CellExpansionTest::alternates);
        });
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(EXPAND);
        for (var key : List.of(EXPAND, ADJUST, ROTOR, ALTERNATES)) {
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

    /// Pay once per half-turn, retain the first loaded part through a jam
    /// and verify the two real wrists alternate without duplicating the load.
    private static void rotor(GameTestHelper t) {
        var world = t.getLevel();
        var shaft = t.absolutePos(new BlockPos(4, 2, 5));
        var copy = shaft.east(4);
        var drive = shaft.below().west();
        var state = PICKER_ARM.get().defaultBlockState().setValue(PickerArmBlock.FACING, EAST);
        world.setBlock(shaft, state, Block.UPDATE_ALL);
        world.setBlock(shaft.below(), POWER_CABLE.get().defaultBlockState(), Block.UPDATE_ALL);
        world.setBlock(shaft.west(), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
        world.setBlock(shaft.east(), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
        var source = bin(t, shaft.west());
        var sink = bin(t, shaft.east());
        source.setItem(0, new ItemStack(IRON_PLATE.get(), 6));
        MachinePorts.resolve(world, shaft, state).with(FEED, WEST).with(PRODUCT, EAST).with(POWER, DOWN)
                .write(world, shaft, state);
        var player = worker(t, shaft.south(2));
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, new ItemStack(ROTARY_GRIPPER.get()));
        PickerArmBlock.refit(world, player, shaft, true);
        var arm = (PickerArmEntity)world.getBlockEntity(shaft);
        t.assertTrue(arm.rotary() && player.getMainHandItem().isEmpty(), "One paid opposing jaw");
        var drawing = ModuleDrawing.capture(player, shaft.west(), shaft.east());
        t.assertValueEqual(drawing.drawWatts, 800, "Straight-through rating");
        supply(player, drawing);
        t.assertValueEqual(player.getInventory().countItem(ROTARY_GRIPPER.get()), 1, "Pay for the extra wrist");
        player.setPos(Vec3.atBottomCenterOf(copy.east(2)));
        var build = new ModulePlacement(player, drawing, copy.north(), CLOCKWISE_90);
        t.assertValueEqual(build.issue, ModuleIssue.CLEAR, "Rotate a twin head");
        build.build();
        t.assertTrue(player.getInventory().isEmpty() && bin(t, copy.north()).isEmpty()
                && world.getBlockState(copy).getValue(PickerArmBlock.ROTARY), "No cloned source, no free gripper");
        var survey = ModuleDrawing.capture(player, copy.north(), copy.south());
        t.assertValueEqual(survey.drawWatts, 800, "Rotated twin still in line");
        var reclaim = new ModuleService.Ask(1, 1, ModuleService.Job.RECOVER, 1);
        var result = new ModuleWork(player, copy.north(), survey, reclaim).evaluate();
        t.assertValueEqual(result.result(), ModuleService.Result.DONE, "Pack a fitted assembly");
        t.assertTrue(world.isEmptyBlock(copy) && player.getInventory().countItem(ROTARY_GRIPPER.get()) == 1
                && player.getInventory().countItem(PICKER_ARM_ITEM.get()) == 1, "Refund one of each");
        var around = new net.minecraft.world.phys.AABB(copy).inflate(1.5);
        t.assertTrue(world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, around).isEmpty(),
                "No extra loot after packing");
        feed(t, drive, EAST, 4000);

        int[] counts = {0, -1, -1, -1};
        var seq = t.startSequence();
        for (int tick = 0; tick < 138; tick++) {
            int time = tick;
            seq.thenExecuteAfter(1, () -> {
                if (counts[1] == -1 && arm.output() == 8) {
                    counts[1] = time;
                    t.assertValueEqual(source.countItem(IRON_PLATE.get()), 5, "Only one real plate held");
                    for (int i = 0; i < sink.getContainerSize(); ++i)
                        sink.setItem(i, new ItemStack(Items.STONE, 64));
                }
                if (arm.phase() == PickerArmEntity.Phase.BLOCKED && counts[2] < 0) {
                    t.assertTrue(arm.output() == 8 && counts[1] >= 0
                            && source.countItem(IRON_PLATE.get()) == 5, "Part retained at full receiving bin");
                    t.assertValueEqual(left(t, drive), 3600, "Both simultaneous motions paid once");
                    counts[2] = time;
                    sink.clearContent();
                }
                int arrived = sink.countItem(IRON_PLATE.get());
                if (arrived > counts[0]) {
                    t.assertValueEqual(arm.output(), 15, "Delivery edge remains visible during the next lift");
                    if (counts[0] > 0) t.assertValueEqual(time - counts[3], PickerArmEntity.HALF, "Skip the empty trip");
                    t.assertValueEqual(arrived, ++counts[0], "Exactly one per turn");
                    counts[3] = time;
                }
                int accounted = arrived + source.countItem(IRON_PLATE.get());
                t.assertValueEqual(accounted, arm.phase() == PickerArmEntity.Phase.TAKEN
                        || arm.phase() == PickerArmEntity.Phase.BLOCKED ? 5 : 6, "No ghost stock");
            });
        }
        seq.thenExecute(() -> {
            t.assertValueEqual(counts[0], 6, "No loss after reopening");
            t.assertTrue(counts[2] >= 0 && arm.output() == 0, "Clear the last pulse");
            t.assertValueEqual(left(t, drive), 1600, "400 J per item in both modes");
            var ports = MachinePorts.resolve(world, shaft, world.getBlockState(shaft));
            ports.with(PRODUCT, NORTH).write(world, shaft, world.getBlockState(shaft));
            var second = worker(t, shaft.south(2));
            t.assertValueEqual(ModuleDrawing.capture(second, shaft.west(), shaft.east()).drawWatts, 400,
                    "A right angle folds the second wrist");
            world.setBlock(shaft.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            PickerArmBlock.refit(world, second, shaft, false);
            t.assertTrue(second.getMainHandItem().is(ROTARY_GRIPPER.get())
                    && !world.getBlockState(shaft).getValue(PickerArmBlock.ROTARY), "Recover the real head by hand");
        }).thenSucceed();
    }

    /// A product sample still selects the original workbench recipe.
    /// An exact, offset or mirrored imprint may choose the higher-yield
    /// tooling; rotating a copy keeps that layout in the table's frame.
    private static void alternates(GameTestHelper t) {
        var level = t.getLevel();
        Item air = Items.AIR, plate = IRON_PLATE.get(), strip = COPPER_STRIP.get();
        Item steel = STEEL_PLATE.get(), copper = Items.COPPER_INGOT;
        Item[][] grids = {
                { air, air, air, air, air, air, air, plate, strip },
                { air, air, air, air, air, air, plate, copper, plate },
                { copper, air, copper, steel, air, steel, copper, air, copper }
        };
        Item[] outputs = { POWER_CABLE_ITEM.get(), SHAFT_ITEM.get(), CHUTE_ITEM.get() };
        int[] defaults = { 8, 4, 4 };
        for (int line = 0; line < grids.length; line++) {
            var src = t.absolutePos(new BlockPos(3, 2, 3 + line * 3));
            var copy = src.east(4);
            var layout = grids[line];
            var product = outputs[line];
            var worker = worker(t, src.east(2));
            var state = JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, SOUTH);
            level.setBlock(src, state, Block.UPDATE_ALL);
            MachinePorts.resolve(level, src, state).with(FEED, WEST).with(PRODUCT, EAST).with(POWER, DOWN)
                    .write(level, src, state);
            var jig = (JigTableEntity)bin(t, src);
            var original = JigPattern.find(level, product, null);
            t.assertTrue(original != null && original.amount() == defaults[line], "Product sample keeps old die");
            for (int i = 0; i < layout.length; i++)
                if (layout[i] != air) jig.setItem(i, new ItemStack(layout[i]));
            jig.capture(level);
            t.assertTrue(jig.product() == product, "Learn " + product + " from real, unchanged parts");
            t.assertTrue(JigPattern.find(level, outputs[(line + 1) % outputs.length], layout) == null,
                    "Cannot substitute a different product for the same pattern");
            var drawing = ModuleDrawing.capture(worker, src, src);
            t.assertValueEqual(drawing.rated.getOrDefault(Item.getId(product), -1).intValue(), 240000,
                    "Eight parts per two-second batch");
            supply(worker, drawing);
            var build = new ModulePlacement(worker, drawing, copy, CLOCKWISE_180);
            t.assertValueEqual(build.issue, ModuleIssue.CLEAR, "Mirror the selected die");
            build.build();
            var other = (JigTableEntity)bin(t, copy);
            t.assertTrue(worker.getInventory().isEmpty() && other.isEmpty(), "No cloned ingredient");
            for (int i = 0; i < layout.length; i++) {
                var expected = layout[i];
                t.assertTrue(other.print(i) == expected && jig.print(i) == expected, "Pocket " + i);
                if (expected == air) continue;
                t.assertTrue(jig.getItem(i).is(expected) && other.canPlaceItem(i, new ItemStack(expected)),
                        "Same once-only input at " + i);
                other.setItem(i, new ItemStack(expected));
            }
            level.setBlock(copy.west(), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(copy.below(), POWER_CABLE.get().defaultBlockState(), Block.UPDATE_ALL);
            feed(t, copy.east().below(), WEST, 4000);
        }
        t.startSequence().thenExecuteAfter(90, () -> {
            for (int row = 0; row < grids.length; row++) {
                var copy = t.absolutePos(new BlockPos(7, 2, 3 + row * 3));
                t.assertTrue(bin(t, copy).isEmpty(), "Ingredients actually consumed");
                t.assertValueEqual(bin(t, copy.west()).countItem(outputs[row]), 8, "Eight real units delivered");
                t.assertValueEqual(left(t, copy.east().below()), 4000 - JigTableEntity.WORK_J, "No duplicate work");
            }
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
