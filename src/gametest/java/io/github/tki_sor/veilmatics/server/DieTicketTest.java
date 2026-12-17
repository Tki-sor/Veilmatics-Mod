package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.DOWN;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A rolling update must not cost a running workshop its signed queue, nor
/// turn the order book into an alternative way of learning the technology.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class DieTicketTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_inherited_order");

    private static final Identifier RACE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_competing_goods");

    private static final Identifier DIE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_not_an_oak_sample");

    private static final Identifier CALL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_request_materials");
    private static final Identifier RAW = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_request_blanks");

    private static final Identifier LATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_skips_starved_order");

    private static final Identifier LOOP = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_surplus_loop");

    private static final Identifier TWIN = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_parallel_cuts");

    private static final Identifier SAG = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_shared_breaker");

    private static final Identifier COPY = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_copy_stock");

    private static final Identifier EXTRA = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_extra_delivery");
    private static final Identifier REFIT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_refit_opt_in");
    private static final Identifier SIGN = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_signed_tooling");
    private static final Identifier WOOD = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_timber_stock");
    private static final Identifier CART = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_carriage_works");
    private static final Identifier TRACK = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_track_shop");
    private static final Identifier THERMAL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_thermal_parts");

    private static final Identifier STRIP = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_folded_orders");
    private static final Identifier RACK = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_order_rack");

    private DieTicketTest() {}

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ID, DieTicketTest::resume);
            registry.register(RACE, DieTicketTest::compete);
            registry.register(DIE, DieTicketTest::retain);
            registry.register(CALL, t -> supply(t, CALL));
            registry.register(RAW, t -> supply(t, RAW));
            registry.register(LATE, t -> supply(t, LATE));
            registry.register(LOOP, t -> supply(t, LOOP));
            registry.register(TWIN, t -> supply(t, TWIN));
            registry.register(SAG, t -> supply(t, SAG));
            registry.register(COPY, DieTicketTest::copyStock);
            registry.register(TRACK, DieTicketTest::railway);
            registry.register(THERMAL, DieTicketTest::thermalEquipment);
            registry.register(CART, DieTicketTest::carriage);
            registry.register(WOOD, DieTicketTest::timber);
            registry.register(EXTRA, DieTicketTest::extra);
            registry.register(SIGN, DieTicketTest::drawings);
            registry.register(RACK, DieTicketTest::rack);
            registry.register(STRIP, DieTicketTest::strip);
            registry.register(REFIT, DieTicketTest::refit);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        for (var id : List.of(ID, RACE, DIE, CALL, RAW, LATE, LOOP, TWIN, SAG, COPY, TRACK, THERMAL, CART, WOOD, EXTRA, SIGN, REFIT, RACK, STRIP)) {
            var data = new TestData<>(event.registerEnvironment(id),
                    Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test"), id == RAW ? 400 : 260, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void reload(GameTestHelper test, BlockPos pos, boolean old, boolean wrongTicket) {
        var level = test.getLevel();
        var at = test.absolutePos(pos);
        var drum = test.getBlockEntity(pos, DieDrumEntity.class);
        var tag = drum.saveWithFullMetadata(level.registryAccess());
        var serial = tag.getLongOr("signed", 0);
        test.assertTrue(serial != 0 && drum.line() == 1, "The first die signed a real shipment");
        if (old) tag.remove("inherited");
        if (wrongTicket) tag.putLong("signed", serial ^ 2);
        var restored = BlockEntity.loadStatic(at, level.getBlockState(at), tag, level.registryAccess());
        test.assertTrue(restored instanceof DieDrumEntity, "Reload indexing head");
        level.removeBlockEntity(at);
        level.setBlockEntity(restored);
        level.scheduleTick(at, DIE_DRUM.get(), 1);
    }

    /// One plate disappears after quotation but before the pick. Leave
    /// that kit unpaid, send the other row once, then refill the first.
    private static void retain(GameTestHelper t) {
        var level = t.getLevel();
        var bed = new BlockPos(5, 2, 5);
        var at = t.absolutePos(bed);
        var belt = BELT_ITEM.get();
        t.setBlock(bed, JIG_TABLE.get());
        var jig = t.getBlockEntity(bed, JigTableEntity.class);
        var key = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "belt");
        jig.industrial(level, new ItemStack(belt), key);
        var saved = jig.saveWithFullMetadata(level.registryAccess());
        var restored = BlockEntity.loadStatic(at, jig.getBlockState(), saved, level.registryAccess());
        t.assertTrue(restored instanceof JigTableEntity, "Die reload");
        var note = jig.blueprint(new ModuleRule.Source(level, at, jig.getBlockState(), null, p -> false), false);
        t.setBlock(bed.east(), JIG_TABLE.get());
        var copy = t.getBlockEntity(bed.east(), JigTableEntity.class);
        t.assertTrue(copy.installDie(level, note), "Paste the selected ordinary drawing");
        for (var table : List.of(jig, (JigTableEntity) restored, copy)) {
            var die = table.drawing(level, belt);
            t.assertTrue(table.product() == belt && die != null && die.amount() == 6 && die.interchangeable(0)
                    && die.fits(0, new ItemStack(Items.SPRUCE_PLANKS)), "Wood species are still interchangeable");
            t.assertTrue(table.alternatives(level, belt).isEmpty(), "No automatic switch to the bearing drawing");
        }
        copy.setSample(level, new ItemStack(belt));
        t.assertTrue(!copy.alternatives(level, belt).isEmpty(), "A new generic sample lets the drum choose again");
        t.succeed();
    }

    /// A full reserve is not an instruction to do nothing at a new
    /// post. The turned line must make and then replace its own belts.
    private static void copyStock(GameTestHelper t) {
        var level = t.getLevel();
        var jig = new BlockPos(4, 2, 5);
        var bed = jig.west();
        var base = t.absolutePos(jig);
        var worker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "fitters"));
        worker.setPos(Vec3.atBottomCenterOf(base.south()));
        WorkshopReach.update(worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        t.setBlock(jig, JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
        t.setBlock(bed, LOCATOR_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
        t.setBlock(bed.above(), AssemblyGantryBlock.fit(level, t.absolutePos(bed.above())));
        t.setBlock(jig.north(), DIE_DRUM.get().defaultBlockState().setValue(DieDrumBlock.FACING, SOUTH));
        t.setBlock(bed.west(), WORKS_CRATE.get());
        t.setBlock(jig.east(), WORKS_CRATE.get());
        for (var pos : List.of(bed, jig)) {
            var block = t.getBlockState(pos);
            var at = t.absolutePos(pos);
            var ports = MachinePorts.resolve(level, at, block).with(FEED, WEST).with(PRODUCT, EAST).with(POWER, DOWN);
            if (pos.equals(bed)) ports = ports.with(REAGENT, NORTH).with(MEDIUM, SOUTH);
            ports.write(level, at, block);
        }
        var belt = BELT_ITEM.get();
        var old = t.getBlockEntity(jig.east(), BarrelBlockEntity.class);
        old.setItem(0, new ItemStack(belt, 12));
        var drum = t.getBlockEntity(jig.north(), DieDrumEntity.class);
        drum.restock(level, worker, new KitDocketItem.Bill(List.of(new KitOrder(belt, 12))));
        t.assertTrue(drum.restocking(), "Original reserve is active");
        var pin = base.north().west(2);
        var crop = ModuleDrawing.capture(worker, pin, base.above());
        t.assertTrue(crop.parts.stream().anyMatch(part -> part.shape().is(DIE_DRUM.get())
                && part.note().equals(ModuleRule.Note.EMPTY)), "Never link a partial copy to an unrelated chest");
        var drawing = ModuleDrawing.capture(worker, pin, base.above().east());
        var bag = worker.getInventory();
        int slot = 9;
        for (var cost : drawing.bill) bag.setItem(slot++, new ItemStack(cost.item(), cost.count()));
        var copy = new BlockPos(9, 2, 5);
        var turned = t.absolutePos(copy);
        worker.setPos(Vec3.atBottomCenterOf(turned.west()));
        var placement = new ModulePlacement(worker, drawing, turned.east().north(2), Rotation.CLOCKWISE_90);
        t.assertValueEqual(placement.issue, ModuleIssue.CLEAR, "Copy includes its own industrial crate");
        placement.build();
        var head = t.getBlockEntity(copy.east(), DieDrumEntity.class);
        var fresh = t.getBlockEntity(copy.south(), BarrelBlockEntity.class);
        var stock = t.getBlockEntity(copy.north(2), BarrelBlockEntity.class);
        t.assertTrue(head.restocking() && head.line() == 0 && head.shutters() == 0 && fresh.isEmpty()
                && stock.isEmpty() && bag.isEmpty(), "Fresh receipt, no duplicated items, all shells paid for");
        var power = copy.north().west().below();
        t.setBlock(power, POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, EAST)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY));
        for (var pos : List.of(copy.north().below(), copy.below()))
            t.setBlock(pos, PowerCableBlock.connections(level, t.absolutePos(pos), POWER_CABLE.get().defaultBlockState(), Set.of()));
        stock.setItem(0, new ItemStack(Items.CHERRY_PLANKS, 4));
        stock.setItem(1, new ItemStack(Items.SPRUCE_PLANKS, 5));
        stock.setItem(2, new ItemStack(Items.COPPER_INGOT, 3));
        stock.setItem(3, new ItemStack(SHAFT_ITEM.get(), 6));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(head.phase() == DieDrumEntity.Phase.READY
                        && fresh.countItem(belt) == 12, "First twelve from the new line"))
                .thenExecute(() -> t.assertValueEqual(fresh.removeItem(0, 6).getCount(), 6, "A builder took six belts"))
                .thenWaitUntil(() -> t.assertTrue(fresh.countItem(belt) == 12 && stock.isEmpty(),
                        "Only the missing six were replaced"))
                .thenExecute(() -> {
                    t.assertValueEqual(old.countItem(belt), 12, "Original warehouse intact");
                    int left = EnergyBuffer.storedJ(level, t.absolutePos(power), t.getBlockState(power));
                    t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - left,
                            3 * JigTableEntity.WORK_J, "Exactly three batches");
                }).thenSucceed();
    }

    /// A real Analyzer needs one shaft and a cable. Both tools draw from
    /// the same stack of copper and the same terminal. Two of three plates
    /// must be left for the parent; the third can go into the cable die.
    private static void parallel(GameTestHelper t, BlockPos bed, BlockPos bay, BlockPos jig, BlockPos power,
                                 BarrelBlockEntity store, BarrelBlockEntity out, boolean sag) {
        var level = t.getLevel();
        var other = bay.north();
        t.setBlock(other, WORKS_CRATE.get());
        t.setBlock(other.above(), PREASSEMBLY_HEAD.get());
        if (!sag) {
            var fitter = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "bridge-rating"));
            fitter.setPos(Vec3.atBottomCenterOf(t.absolutePos(bed.south())));
            WorkshopReach.update(fitter.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
            var sheet = ModuleDrawing.capture(fitter, t.absolutePos(other), t.absolutePos(jig.above()));
            var single = ModuleDrawing.capture(fitter, t.absolutePos(bay), t.absolutePos(jig.above()));
            t.assertValueEqual(single.drawWatts, 2000, "A single tool alternates with its locator");
            t.assertValueEqual(sheet.drawWatts, 3000, "Two paid tools plus the finishing press");
            var hung = new ModuleDrawing(sheet.span, sheet.parts.stream()
                    .filter(p -> !p.offset().equals(BlockPos.ZERO)).toList());
            t.assertValueEqual(hung.drawWatts, 2000, "A suspended tool without its warehouse costs no extra watts");
            var loose = new ModuleDrawing(sheet.span, sheet.parts.stream()
                    .filter(p -> !p.shape().is(KITTING_RAIL.get())).toList());
            t.assertValueEqual(loose.drawWatts, 2000, "A cropped or disconnected truss has no controller");
        }
        var spare = t.getBlockEntity(other, BarrelBlockEntity.class);
        var one = t.getBlockEntity(bay.above(), PreassemblyHeadEntity.class);
        var two = t.getBlockEntity(other.above(), PreassemblyHeadEntity.class);
        store.setItem(0, new ItemStack(IRON_PLATE.get(), 3));
        store.setItem(1, new ItemStack(Items.GLASS));
        store.setItem(2, new ItemStack(Items.CRAFTING_TABLE));
        store.setItem(3, new ItemStack(Items.REDSTONE));
        store.setItem(4, new ItemStack(Items.COPPER_INGOT, 3));
        store.setItem(5, new ItemStack(Items.IRON_INGOT, 2));
        var product = INDUSTRIAL_ANALYZER_ITEM.get();
        var table = t.getBlockEntity(jig, JigTableEntity.class);
        table.setSample(level, new ItemStack(product));
        var sent = PreassemblyHeadEntity.Phase.SENT;
        var seq = t.startSequence();
        if (sag) {
            // Half of the last dual stroke is all that remains in the cell.
            // One arm finishes; the other must retain its 1.5 kJ spring.
            t.assertTrue(EnergyBuffer.storeJ(level, t.absolutePos(power), t.getBlockState(power), 3500), "Prime 3.5 kJ");
            seq.thenWaitUntil(() -> t.assertTrue(one.phase(level.getGameTime()) == sent
                    && two.phase(level.getGameTime()) == PreassemblyHeadEntity.Phase.POWER, "One head coasts to a stop"))
                    .thenExecute(() -> {
                        var crew = t.getBlockEntity(bed, LocatorTableEntity.class).stroke(level.getGameTime());
                        t.assertTrue(crew != null && crew.assigned() == 2 && crew.running() == 1
                                && crew.draw() == JigTableEntity.STEP_J, "Real brownout at two sockets");
                        t.assertValueEqual(two.charge(), 1500, "Do not waste the other spring");
                    }).thenIdle(21).thenExecute(() -> {
                        var crew = t.getBlockEntity(bed, LocatorTableEntity.class).stroke(level.getGameTime());
                        t.assertTrue(crew != null && crew.assigned() == 1 && crew.part() == two.part()
                                && crew.phase() == PreassemblyHeadEntity.Phase.POWER && crew.draw() == 0,
                                "Show the partly wound head, not the empty one");
                        t.assertTrue(EnergyBuffer.storeJ(level, t.absolutePos(power), t.getBlockState(power), 2500),
                                "Only 500 J left for the head and 2 kJ for the complete kit");
                    }).thenWaitUntil(() -> t.assertTrue(two.phase(level.getGameTime()) == sent,
                            "The same head finishes and unloads"));
        } else seq.thenWaitUntil(() -> {
            long now = level.getGameTime();
            t.assertTrue(one.phase(now) == sent && two.phase(now) == sent && one.last() == two.last(),
                    "Shaft and cable must land on one stroke: " + one.phase(now) + "/" + two.phase(now));
        }).thenExecute(() -> {
            t.assertTrue(one.part() != two.part(), "The second tool must not duplicate the first die");
            t.assertValueEqual(store.countItem(IRON_PLATE.get()), 2, "Parent material reserved");
            t.assertValueEqual(store.countItem(Items.COPPER_INGOT), 0, "Each tool debits once");
            var condition = ModuleBench.read(level, t.absolutePos(bed));
            var crew = t.getBlockEntity(bed, LocatorTableEntity.class).stroke(level.getGameTime());
            t.assertTrue(crew != null && crew.running() == 2 && crew.other() != Items.AIR,
                    "The operator sees two distinct orders at one bridge");
            t.assertValueEqual(crew.draw(), 2 * JigTableEntity.STEP_J, "Meter both active heads");
            t.assertValueEqual(condition.stop(), ModuleBench.Stop.PREPARING, "Follow the loaded tools");
            t.assertValueEqual(condition.supply(), 0, "Do not flag a missing blank while it is being cut");
            t.assertValueEqual(condition.items(), 0, "No phantom final products");
        });
        seq.thenWaitUntil(() -> t.assertValueEqual(out.countItem(product), 1, "Analyzer delivered"))
                .thenIdle(24).thenExecute(() -> {
                    var shaft = SHAFT_ITEM.get();
                    var cable = POWER_CABLE_ITEM.get();
                    t.assertValueEqual(store.countItem(shaft) + spare.countItem(shaft), 3, "Three spare shafts");
                    t.assertValueEqual(store.countItem(cable) + spare.countItem(cable), 7, "Seven spare cables");
                    t.assertValueEqual(store.countItem(IRON_PLATE.get()), 0, "The final die used both plates");
                    int left = EnergyBuffer.storedJ(level, t.absolutePos(power), t.getBlockState(power));
                    t.assertValueEqual((sag ? 6000 : Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY) - left,
                            3 * JigTableEntity.WORK_J, "Pay for both tools and exactly one Analyzer");
                }).thenSucceed();
    }

    /// Two opposing suppliers may see the same empty shelf in the same tick.
    /// A dry drum should ask for one kit, not two. A preassembly head may
    /// convert real ingots and retain the spare shafts for the next job.
    private static void supply(GameTestHelper t, Identifier task) {
        boolean raw = task == RAW;
        boolean mixed = task == LATE;
        var level = t.getLevel();
        var bed = new BlockPos(6, 2, 5);
        var jig = bed.east();
        var bay = bed.west(2);
        var power = bay.below();
        t.setBlock(bed, LOCATOR_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
        t.setBlock(jig, JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
        t.setBlock(bed.above(), AssemblyGantryBlock.fit(level, t.absolutePos(bed.above())));
        for (var pos : List.of(bed, jig)) {
            var block = t.getBlockState(pos);
            var at = t.absolutePos(pos);
            var routing = MachinePorts.resolve(level, at, block).with(FEED, WEST).with(PRODUCT, EAST).with(POWER, DOWN);
            if (pos.equals(bed)) routing = routing.with(REAGENT, NORTH).with(MEDIUM, SOUTH);
            routing.write(level, at, block);
            t.assertTrue(routing.holds(level, at, block), "Supply bridge ports");
        }
        t.setBlock(jig.north(), DIE_DRUM.get().defaultBlockState().setValue(DieDrumBlock.FACING, SOUTH));
        t.setBlock(bay, WORKS_CRATE.get());
        t.setBlock(bed.west().above(), KITTING_RAIL.get());
        t.setBlock(bay.above(), raw || task == TWIN || task == SAG ? PREASSEMBLY_HEAD.get() : STOCK_GRIP.get());
        t.setBlock(jig.east(), Blocks.BARREL);
        t.setBlock(power, POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, EAST)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY));
        for (var p : List.of(bed.west().below(), bed.below(), jig.below()))
            t.setBlock(p, PowerCableBlock.connections(level, t.absolutePos(p), POWER_CABLE.get().defaultBlockState(), Set.of()));
        var store = t.getBlockEntity(bay, BarrelBlockEntity.class);
        var out = t.getBlockEntity(jig.east(), BarrelBlockEntity.class);
        var drum = t.getBlockEntity(jig.north(), DieDrumEntity.class);
        if (task == TWIN || task == SAG) {
            parallel(t, bed, bay, jig, power, store, out, task == SAG);
            return;
        }
        for (var side : List.of(NORTH, SOUTH)) {
            var flow = side.getOpposite();
            var feeder = bay.relative(side, 3);
            var source = bay.relative(side, 4);
            t.setBlock(source, Blocks.BARREL);
            t.setBlock(feeder, DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING, flow));
            t.getBlockEntity(feeder, DemandFeederEntity.class).installPitch(3);
            for (int n = 1; n <= 2; n++)
                t.setBlock(bay.relative(side, n), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, flow));
            var bin = t.getBlockEntity(source, BarrelBlockEntity.class);
            bin.setItem(0, mixed ? new ItemStack(Items.STONE, 6) : new ItemStack(Items.COPPER_INGOT, 2));
            if (raw) {
                bin.setItem(1, new ItemStack(Items.SPRUCE_PLANKS, 3));
                bin.setItem(2, new ItemStack(Items.IRON_INGOT, 2));
            } else bin.setItem(1, new ItemStack(IRON_PLATE.get(), mixed ? 2 : 1));
        }
        var target = raw ? BELT_ITEM.get() : mixed ? MILL_FLOOR_ITEM.get() : POWER_CABLE_ITEM.get();
        boolean returning = task == LOOP;
        if (returning) {
            var back = jig.north(2);
            t.setBlock(back, WORKS_CRATE.get());
            var bin = t.getBlockEntity(back, BarrelBlockEntity.class);
            bin.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
            bin.setItem(1, new ItemStack(target, 6));
            t.setBlock(back.east(), DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING, EAST));
            t.getBlockEntity(back.east(), DemandFeederEntity.class).installPitch(3);
            var belt = BELT.get().defaultBlockState();
            t.setBlock(back.east(2), belt.setValue(TransportBlock.FACING, SOUTH));
            t.setBlock(back.east(2).south(), belt.setValue(TransportBlock.FACING, WEST));
            t.setBlock(back.east().south(), belt.setValue(TransportBlock.FACING, SOUTH));
        }
        int amount = returning ? 3 : raw ? 6 : mixed ? 32 : 8;
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "supply-user"));
        var order = new KitOrder(target, amount);
        // Nobody on either line has planks for the first drawing. Both
        // lanes should still be able to fill the floor job that follows.
        var rows = mixed ? List.of(new KitOrder(WATER_WHEEL_ITEM.get(), 1), order) : List.of(order);
        drum.restock(level, actor, new KitDocketItem.Bill(rows));
        var expected = mixed ? DieDrumEntity.Phase.DRY : DieDrumEntity.Phase.READY;
        var trace = java.util.EnumSet.noneOf(ModuleBench.Stop.class);
        t.startSequence().thenWaitUntil(() -> {
            if (returning) trace.add(ModuleBench.read(level, t.absolutePos(jig)).stop());
            t.assertTrue(out.countItem(target) == amount && drum.phase() == expected,
                    "Converging supply belts reckon one bill: " + drum.phase());
        }).thenIdle(26).thenExecute(() -> {
            if (returning) t.assertTrue(trace.contains(ModuleBench.Stop.RECLAIMING),
                    "A returning cable is not a request for a fresh batch: " + trace);
            if (mixed) {
                var read = ModuleBench.read(level, t.absolutePos(jig));
                t.assertValueEqual(read.stop(), ModuleBench.Stop.MATERIAL, "Trace the missing water wheel kit");
                t.assertValueEqual(read.supply(), Item.getId(drum.shortage()), "Report the missing component, not the old floor die");
            }
            t.assertValueEqual(out.countItem(target), amount, "One finished kit");
            var north = t.getBlockEntity(bay.north(4), BarrelBlockEntity.class);
            var south = t.getBlockEntity(bay.south(4), BarrelBlockEntity.class);
            if (returning) {
                var bin = t.getBlockEntity(jig.north(2), BarrelBlockEntity.class);
                t.assertValueEqual(bin.countItem(target), 3, "Only three spare cables return");
                t.assertValueEqual(bin.countItem(Items.COBBLESTONE), 5, "No other goods leave the return crate");
                t.assertTrue(store.isEmpty(), "No ingredients staged for an order covered by the return belt");
                t.assertValueEqual(north.countItem(Items.COPPER_INGOT) + south.countItem(Items.COPPER_INGOT), 4,
                        "Raw copper stays upstream");
                t.assertValueEqual(EnergyBuffer.storedJ(level, t.absolutePos(power), t.getBlockState(power)),
                        Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY, "No phantom machining");
                return;
            }
            var stock = mixed ? Items.STONE : Items.COPPER_INGOT;
            t.assertValueEqual(north.countItem(stock) + south.countItem(stock), mixed ? 6 : 2,
                    "One kit remains upstream");
            if (raw) {
                t.assertValueEqual(north.countItem(Items.SPRUCE_PLANKS) + south.countItem(Items.SPRUCE_PLANKS), 3,
                        "Three planks still on the shelves");
                t.assertValueEqual(north.countItem(Items.IRON_INGOT) + south.countItem(Items.IRON_INGOT), 2,
                        "Two ingots still on the shelves");
                t.assertValueEqual(store.countItem(SHAFT_ITEM.get()), 2, "Reserve spare shafts");
            } else {
                t.assertValueEqual(north.countItem(IRON_PLATE.get()) + south.countItem(IRON_PLATE.get()),
                        mixed ? 2 : 1, "Opposite line sees the plate before it docks");
                t.assertTrue(store.isEmpty(), "No extra parts");
            }
            int remaining = EnergyBuffer.storedJ(level, t.absolutePos(power), t.getBlockState(power));
            t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - remaining,
                    (raw ? 2 : 1) * JigTableEntity.WORK_J, "Only charge actual jobs");
        }).thenSucceed();
    }

    private record Shop(BlockPos bed, BlockPos jig, BlockPos head, BlockPos power,
                        BarrelBlockEntity store, BarrelBlockEntity out) {
        void energize(GameTestHelper t) {
            var level = t.getLevel();
            t.setBlock(power, POWER_ACCUMULATOR.get().defaultBlockState()
                    .setValue(PowerAccumulatorBlock.FACING, EAST).setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY));
            for (var p : List.of(bed.west().below(), bed.below(), jig.below()))
                t.setBlock(p, PowerCableBlock.connections(level, t.absolutePos(p), POWER_CABLE.get().defaultBlockState(), Set.of()));
        }
    }

    private static Shop shop(GameTestHelper t) {
        var level = t.getLevel();
        var bed = new BlockPos(5, 2, 5);
        var jig = bed.east();
        var head = jig.north();
        var power = bed.west(2).below();
        t.setBlock(bed, LOCATOR_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
        t.setBlock(jig, JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
        t.setBlock(bed.above(), AssemblyGantryBlock.fit(level, t.absolutePos(bed.above())));
        for (var pos : List.of(bed, jig)) {
            var block = t.getBlockState(pos);
            var at = t.absolutePos(pos);
            var routing = MachinePorts.resolve(level, at, block).with(FEED, WEST).with(PRODUCT, EAST).with(POWER, DOWN);
            routing.write(level, at, block);
            t.assertTrue(routing.holds(level, at, block), "Ports face supplies, cable and warehouse");
        }
        t.setBlock(head, DIE_DRUM.get().defaultBlockState().setValue(DieDrumBlock.FACING, SOUTH));
        t.setBlock(bed.west(), Blocks.BARREL);
        t.setBlock(jig.east(), Blocks.BARREL);
        var store = t.getBlockEntity(bed.west(), BarrelBlockEntity.class);
        var out = t.getBlockEntity(jig.east(), BarrelBlockEntity.class);
        return new Shop(bed, jig, head, power, store, out);
    }

    private static KitOrder named(Item item, int target, String key) {
        var drawing = DieMark.forItem(item).stream().filter(mark -> mark.recipe().getPath().equals(key))
                .findFirst().orElseThrow();
        return new KitOrder(item, target, drawing.code());
    }

    /// A folded set is a stack of paid sheets, not a reusable blueprint.
    /// Exercise shared subassemblies without unlocking other players' tests.
    private static void strip(GameTestHelper t) {
        var l = t.getLevel();
        var shop = shop(t);
        var pos = shop.head().above();
        t.setBlock(pos, ORDER_RACK.get().defaultBlockState().setValue(OrderRackBlock.FACING, DOWN));
        var rack = t.getBlockEntity(pos, OrderRackEntity.class);
        var worker = new FakePlayer(l, new GameProfile(UUID.randomUUID(), "paper-fold"));
        var bag = worker.getInventory();
        var goal = new KitOrder(SPLITTER_ITEM.get(), 2);
        var split = new KitDocketItem.Bill(List.of(goal));
        var shaft = new KitQuote.Choice(List.of(SHAFT_ITEM.get()));
        var belt = new KitQuote.Choice(List.of(BELT_ITEM.get()));
        var copper = new KitQuote.Choice(List.of(Items.COPPER_INGOT));
        var board = new KitQuote.Choice(List.of(Items.SPRUCE_PLANKS, Items.BIRCH_PLANKS));
        var iron = new KitQuote.Choice(List.of(Items.IRON_INGOT));
        var estimate = new KitQuote(1, split, List.of(new KitQuote.Formula(1, List.of(copper, belt, shaft, belt))),
                List.of(new KitQuote.Cut(BELT_ITEM.get(), 6, List.of(board, board, board, shaft, copper, shaft), 0),
                        new KitQuote.Cut(SHAFT_ITEM.get(), 4, List.of(iron, copper, iron),
                                DieMark.forItem(SHAFT_ITEM.get()).getFirst().code())), List.of());
        var run = DocketRun.plan(estimate, bag, -1).run();
        t.assertTrue(run != null && run.pages().size() == 3, "Two levels of parts and the final order");
        t.assertTrue(run.pages().getFirst().total() == 4 && run.pages().get(1).total() == 6
                        && run.order().total() == 2, "Pool the common shafts before rounding a batch");
        var stock = DocketRun.plan(estimate, bag, -1, Set.of(BELT_ITEM.get())).run();
        t.assertTrue(stock != null && stock.pages().size() == 2
                        && stock.pages().getFirst().rows().getFirst().item() == SHAFT_ITEM.get()
                        && stock.pages().getFirst().total() == 4,
                "Take spare belts from another line while still making the splitter shafts");
        t.assertTrue(DocketRun.plan(estimate, bag, -1, Set.of(BELT_ITEM.get(), SHAFT_ITEM.get())).problem()
                        == DocketRun.Problem.SIMPLE, "No redundant slips for externally supplied parts");
        bag.setItem(0, new ItemStack(SPLITTER_ITEM.get(), 2));
        t.assertTrue(DocketRun.plan(estimate, bag, -1).problem() == DocketRun.Problem.EMPTY,
                "Do not print blank orders");
        for (int i = 0; i < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; i++)
            bag.setItem(i, new ItemStack(Items.COBBLESTONE));
        bag.setItem(7, new ItemStack(Items.PAPER, 2));
        t.assertTrue(!PaperCopy.issueRun(worker, run) && bag.countItem(Items.PAPER) == 2,
                "Insufficient paper must not partially pay");
        bag.setItem(2, new ItemStack(Items.PAPER, 6));
        t.assertTrue(PaperCopy.issueRun(worker, run) && bag.countItem(Items.PAPER) == 5,
                "An exhausted pile becomes the only free slot");
        var folded = bag.removeItem(7, 1);
        t.assertTrue(run.equals(folded.get(PRINT_RUN.get())) && !folded.has(EQUIPMENT_BILL.get()),
                "A folded strip cannot be mistaken for a single order");
        rack.setItem(0, KitDocketItem.issue(split));
        rack.setItem(1, KitDocketItem.issue(split));
        rack.offer(folded);
        t.assertTrue(!folded.isEmpty() && rack.waiting() == 2, "All sheets or none");
        rack.removeItem(0, 1);
        rack.offer(folded);
        t.assertTrue(folded.isEmpty() && rack.waiting() == 4, "Consume one folded set");
        rack.removeItem(0, 1);
        for (int i = 0; i < 3; i++) {
            var opened = rack.removeItem(0, 1);
            t.assertTrue(ItemStack.matches(opened, run.open(i)) && !opened.has(PRINT_RUN.get()),
                    "A torn sheet cannot generate another copy");
        }
        t.assertTrue(rack.isEmpty(), "Every sheet accounted for");
        t.succeed();
    }

    /// Two separately signed work orders must not turn into two runs of
    /// the first order when the rack and the die unload mid-change.
    private static void rack(GameTestHelper t) {
        var l = t.getLevel();
        var shop = shop(t);
        var pos = shop.head().above();
        t.setBlock(pos, ORDER_RACK.get().defaultBlockState().setValue(OrderRackBlock.FACING, DOWN));
        var rack = t.getBlockEntity(pos, OrderRackEntity.class);
        var wire = KitDocketItem.issue(new KitDocketItem.Bill(List.of(named(POWER_CABLE_ITEM.get(), 16, "cable_from_wire"))));
        var axle = KitDocketItem.issue(new KitDocketItem.Bill(List.of(named(SHAFT_ITEM.get(), 8, "shaft_from_plates"))));
        shop.store().setItem(0, new ItemStack(IRON_PLATE.get(), 6));
        shop.store().setItem(1, new ItemStack(Items.COPPER_INGOT, 2));
        shop.store().setItem(2, new ItemStack(COPPER_WIRE.get(), 8));
        shop.energize(t);
        t.setBlock(pos.above(), Blocks.REDSTONE_BLOCK);
        rack.setItem(0, wire);
        rack.setItem(1, axle);
        t.assertTrue(!rack.canPlaceItem(2, new ItemStack(Items.PAPER))
                && !rack.canTakeItemThroughFace(0, wire, NORTH), "Only printed work orders enter; no input extraction");
        rack.step(l);
        t.assertTrue(!rack.clipped() && rack.waiting() == 2, "Redstone holds the queue");
        t.setBlock(pos.above(), Blocks.AIR);
        rack.step(l);
        t.assertTrue(rack.clipped() && rack.waiting() == 1 && rack.returned() == 0, "One original in each tray");
        for (var cell : List.of(pos, shop.head())) {
            var at = t.absolutePos(cell);
            var be = l.getBlockEntity(at);
            var tag = be.saveWithFullMetadata(l.registryAccess());
            var restored = BlockEntity.loadStatic(at, l.getBlockState(at), tag, l.registryAccess());
            t.assertTrue(restored != null, "Reload both ends of the paper path");
            l.removeBlockEntity(at);
            l.setBlockEntity(restored);
            l.scheduleTick(at, l.getBlockState(at).getBlock(), 2);
        }
        var live = t.getBlockEntity(pos, OrderRackEntity.class);
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(live.returned(), 2, "Both physical sheets come back"))
                .thenExecute(() -> {
                    t.assertValueEqual(shop.out().countItem(POWER_CABLE_ITEM.get()), 16, "Wire order ran once");
                    t.assertValueEqual(shop.out().countItem(SHAFT_ITEM.get()), 8, "Shaft order ran once");
                    t.assertTrue(!live.clipped() && live.waiting() == 0 && live.signal() == 15,
                            "The lower tray is signalled, with nothing queued");
                    var receipt = live.removeItem(5, 1);
                    t.assertTrue(ItemStack.matches(receipt, wire), "The first receipt is the first signed work order");
                    live.setItem(5, receipt);
                    live.step(l);
                    t.assertTrue(live.returned() == 2 && live.waiting() == 0 && !live.clipped(),
                            "A failed hopper move cannot replay the order");
                    t.assertTrue(ItemStack.matches(live.removeItem(5, 1), wire)
                            && ItemStack.matches(live.removeItem(6, 1), axle) && live.isEmpty(), "Physical paper conserved");
                }).thenSucceed();
    }

    /// A two-die ticket lives on the paper, not on the machine. Wire and
    /// plate are the only inputs to be used even though both ordinary bills
    /// can also be met, including after saving between the two shipments.
    private static void drawings(GameTestHelper t) {
        var level = t.getLevel();
        var shop = shop(t);
        var cable = named(POWER_CABLE_ITEM.get(), 16, "cable_from_wire");
        var axles = named(SHAFT_ITEM.get(), 8, "shaft_from_plates");
        var standard = named(POWER_CABLE_ITEM.get(), 8, "power_cable");
        t.assertTrue(cable.equals(AssemblyProgram.order(cable.item(), "power_cable/cable_from_wire", 16))
                        && standard.equals(AssemblyProgram.order(cable.item(), "power_cable/power_cable", 8))
                        && axles.equals(AssemblyProgram.order(axles.item(), "shaft", 8)),
                "The JEI drawing maps to the exact preferred, regular or secondary die");
        t.assertTrue(AssemblyProgram.order(cable.item(), "shaft", 16) == null
                        && AssemblyProgram.order(cable.item(), "power_cable", 0) == null
                        && new KitOrder(Items.RAIL, 16).equals(AssemblyProgram.order(Items.RAIL, "rail", 16)),
                "Ticket links reject mismatches but keep shop-only drawings");
        var bill = new KitDocketItem.Bill(List.of(cable, axles));
        var ticket = KitDocketItem.issue(bill);
        t.assertTrue(bill.equals(ticket.get(EQUIPMENT_BILL.get())), "Paper identifies both cuts");
        var max = axles.resize(KitOrder.AMOUNT);
        t.assertTrue(max.equals(KitOrder.parse(max.button())), "Full range survives signed cuts");
        t.assertTrue(KitOrder.parse(0x6ff00001) == null && KitOrder.parse(0x60000001) == null,
                "Unknown and missing tooling are not interpreted as products");
        var part = PickSheet.find(level, cable, 1);
        t.assertTrue(part != null && part.result() == 16 && part.plan()[0].test(new ItemStack(COPPER_WIRE.get())),
                "Picking reads the same copper wire as the drawing");
        var plain = PickSheet.find(level, standard, 1);
        t.assertTrue(plain != null && plain.result() == 8 && plain.plan()[0].test(new ItemStack(Items.COPPER_INGOT)),
                "An explicit standard die remains distinct from the station setting");
        t.assertTrue(bill.page(0).stock().rows().stream().allMatch(row -> row.tool() == 0),
                "The shipping case only contains finished goods");

        shop.store().setItem(0, new ItemStack(IRON_PLATE.get(), 3));
        shop.store().setItem(1, new ItemStack(Items.COPPER_INGOT, 8));
        shop.store().setItem(2, new ItemStack(COPPER_WIRE.get(), 4));
        shop.store().setItem(3, new ItemStack(Items.IRON_INGOT, 4));
        shop.energize(t);
        var head = t.getBlockEntity(shop.head(), DieDrumEntity.class);
        head.mount(level, bill);
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(head.line(), 1, "First signed batch"))
                .thenExecute(() -> {
                    t.assertValueEqual(shop.out().countItem(cable.item()), 16, "Full wire batch");
                    t.assertValueEqual(shop.store().countItem(COPPER_WIRE.get()), 0, "Selected copper wire");
                    reload(t, shop.head(), false, false);
                })
                .thenWaitUntil(() -> t.assertTrue(t.getBlockEntity(shop.head(), DieDrumEntity.class).phase()
                        == DieDrumEntity.Phase.DONE, "Read the second die after reload"))
                .thenExecute(() -> {
                    t.assertValueEqual(shop.out().countItem(axles.item()), 8, "Eight plate-cut shafts");
                    t.assertValueEqual(shop.store().countItem(IRON_PLATE.get()), 0, "Exactly three plates");
                    t.assertValueEqual(shop.store().countItem(Items.IRON_INGOT), 4, "Raw iron untouched");
                    t.assertValueEqual(shop.store().countItem(Items.COPPER_INGOT), 7, "Copper for the shafts only");
                    var table = t.getBlockEntity(shop.jig(), JigTableEntity.class);
                    var stamp = KitDocketItem.issue(new KitDocketItem.Bill(List.of(
                            named(SHAFT_ITEM.get(), 4, "shaft"))));
                    table.setSample(level, stamp, true);
                })
                .thenWaitUntil(() -> t.assertValueEqual(shop.out().countItem(axles.item()), 12, "Standard die restored"))
                .thenExecute(() -> {
                    t.assertValueEqual(shop.store().countItem(Items.IRON_INGOT), 2, "Only the new hand-signed delivery");
                    int left = EnergyBuffer.storedJ(level, t.absolutePos(shop.power()), t.getBlockState(shop.power()));
                    t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - left,
                            3 * JigTableEntity.WORK_J, "Two industrial strokes and one ordinary stroke");
                }).thenSucceed();
    }

    /// A replacement delivery must not require emptying the recipient's
    /// shelves. Reload between products and submit the same slip to the
    /// table itself, first as a stock target and then as a new shipment.
    private static void refit(GameTestHelper t) {
        var level = t.getLevel();
        for (var item : List.of(ORE_CRUSHER_ITEM.get(), ROLL_STAND_ITEM.get())) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            var recipe = id.withSuffix("_from_press");
            t.assertTrue(JigPattern.preferred(id).equals(id) && JigPattern.alternatives(level, item).isEmpty(),
                    "Keep unattended manufacturing from taking whole machines");
            var base = AssemblyProgram.order(item, id.getPath(), 1);
            var selected = AssemblyProgram.order(item, id.getPath() + "/" + recipe.getPath(), 1);
            t.assertTrue(base != null && selected != null && !base.equals(selected)
                            && named(item, 1, recipe.getPath()).equals(selected),
                    "Only the explicit conversion page stamps a retrofit");
            var blank = JigPattern.industrial(level, item, recipe);
            var die = DieMark.resolve(level, selected);
            t.assertTrue(blank != null && die != null && blank.countItem(MECHANICAL_PRESS_ITEM.get()) == 1
                            && die.proof(level, blank).is(item), "One complete press feeds each signed rebuild");
            blank.removeItemType(MECHANICAL_PRESS_ITEM.get(), 1);
            t.assertTrue(die.proof(level, blank).isEmpty(), "Cannot convert without a press");
        }
        t.succeed();
    }

    private static void extra(GameTestHelper t) {
        var level = t.getLevel();
        var shop = shop(t);
        var out = shop.out();
        var belts = BELT_ITEM.get();
        var shafts = SHAFT_ITEM.get();
        out.setItem(0, new ItemStack(belts, 8));
        out.setItem(1, new ItemStack(shafts, 3));
        shop.store().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        shop.store().setItem(1, new ItemStack(Items.COPPER_INGOT, 4));
        shop.store().setItem(2, new ItemStack(Items.SPRUCE_PLANKS, 9));
        shop.store().setItem(3, new ItemStack(shafts, 6));
        shop.energize(t);
        var bill = new KitDocketItem.Bill(List.of(new KitOrder(shafts, 4), new KitOrder(belts, 12)));
        var worker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "dispatch"));
        var table = t.getBlockEntity(shop.jig(), JigTableEntity.class);
        var head = t.getBlockEntity(shop.head(), DieDrumEntity.class);
        var gate = new ItemStack(LOT_GATE_ITEM.get());
        worker.setItemInHand(InteractionHand.MAIN_HAND, KitDocketItem.issue(bill));
        worker.setItemInHand(InteractionHand.OFF_HAND, gate);
        java.util.function.Consumer<BlockPos> submit = pos -> {
            var at = t.absolutePos(pos);
            worker.setPos(Vec3.atBottomCenterOf(at.west()));
            var hit = new BlockHitResult(Vec3.atCenterOf(at), NORTH, at, false);
            t.assertTrue(worker.gameMode.useItemOn(worker, level, worker.getMainHandItem(),
                    InteractionHand.MAIN_HAND, hit).consumesAction(), "Hand the paper to this workcell");
        };
        submit.accept(shop.head());
        worker.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(head.line(), 1, "First extra shipment"))
                .thenExecute(() -> {
                    t.assertValueEqual(out.countItem(shafts), 7, "Three on hand plus four shipped");
                    reload(t, shop.head(), false, false);
                }).thenWaitUntil(() -> t.assertTrue(t.getBlockEntity(shop.head(), DieDrumEntity.class).phase()
                        == DieDrumEntity.Phase.DONE, "Finish the resumed shipment"))
                .thenExecute(() -> {
                    t.assertValueEqual(out.countItem(belts), 20, "Old eight plus twelve, exactly once");
                    submit.accept(shop.jig());
                    t.assertValueEqual(table.dialFilled(), 12, "Ordinary order still counts existing stock");
                    worker.setItemInHand(InteractionHand.MAIN_HAND, KitDocketItem.issue(
                            new KitDocketItem.Bill(List.of(new KitOrder(belts, 6)))));
                    worker.setItemInHand(InteractionHand.OFF_HAND, gate);
                    submit.accept(shop.jig());
                    t.assertValueEqual(table.dialFilled(), 0, "Only a fresh delivery can fill this slip");
                    t.assertTrue(gate.getCount() == 1 && worker.getMainHandItem().is(SITE_DOCKET.get()),
                            "Both the gauge and work order are reusable");
                }).thenWaitUntil(() -> t.assertValueEqual(out.countItem(belts), 26, "Extra six delivered"))
                .thenExecute(() -> {
                    t.assertTrue(shop.store().isEmpty(), "Only the newly shipped pieces consumed material");
                    int left = EnergyBuffer.storedJ(level, t.absolutePos(shop.power()), t.getBlockState(shop.power()));
                    t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - left,
                            4 * JigTableEntity.WORK_J, "One shaft batch and three belt batches");
                }).thenSucceed();
    }

    /// A supplier and the sawyer agree on the two sleepers: do not request
    /// oak planks, a third board, or the four rails the shop can make itself.
    private static void timber(GameTestHelper t) {
        var level = t.getLevel();
        var shop = shop(t);
        var store = shop.store();
        var bed = shop.bed();
        var post = bed.west().above();
        t.setBlock(post, KitTrussBlock.frame(level, t.absolutePos(post), PREASSEMBLY_HEAD.get().defaultBlockState()));
        var drum = t.getBlockEntity(shop.head(), DieDrumEntity.class);
        store.setItem(0, new ItemStack(STEEL_PLATE.get(), 4));
        store.setItem(1, new ItemStack(Items.CRIMSON_PLANKS));
        store.setItem(2, new ItemStack(COPPER_WIRE.get()));
        store.setItem(3, new ItemStack(INDUCTION_SPECIMEN.get()));
        store.setItem(4, new ItemStack(Items.REDSTONE));
        var main = JigPattern.find(level, Items.POWERED_RAIL, null);
        var ports = MachinePorts.resolve(level, t.absolutePos(bed), t.getBlockState(bed));
        var stock = PickSheet.inspect(level, t.absolutePos(bed), null, ports, null, 1);
        var offer = Map.of(Items.CHERRY_PLANKS, 5);
        var price = AssemblyCosts.quote(level, main, stock, offer, true);
        t.assertTrue(price != null && price.count() == 1 && price.shortfall() == 0
                && price.parts().getOrDefault(Items.CHERRY_PLANKS, 0) == 1,
                "Hold the crimson sleeper; call exactly one cherry plank");
        var arrival = stock.expecting(Map.of(Items.CHERRY_PLANKS, 1));
        t.assertTrue(AssemblyCosts.quote(level, main, arrival, offer, true) == AssemblyCosts.READY,
                "A plank already on its way covers the entire job");
        store.setItem(5, new ItemStack(Items.CHERRY_PLANKS));
        shop.energize(t);
        drum.mount(level, new KitDocketItem.Bill(List.of(new KitOrder(Items.POWERED_RAIL, 4))));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(drum.phase() == DieDrumEntity.Phase.DONE,
                "Pre-cut sleepers and assemble powered rails")).thenExecute(() -> {
            t.assertValueEqual(shop.out().countItem(Items.POWERED_RAIL), 4, "Powered rails dispatched");
            t.assertValueEqual(store.countItem(Items.RAIL), 12, "Unneeded plain rails remain in the input bay");
            t.assertTrue(store.countItem(Items.CHERRY_PLANKS) == 0 && store.countItem(Items.CRIMSON_PLANKS) == 0,
                    "The quote is backed by two actual planks");
            int left = EnergyBuffer.storedJ(level, t.absolutePos(shop.power()), t.getBlockState(shop.power()));
            t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - left,
                    2 * JigTableEntity.WORK_J, "Pay for one preparatory cut and one finishing cut");
        }).thenSucceed();
    }

    private static void carriage(GameTestHelper t) {
        var level = t.getLevel();
        var shop = shop(t);
        var drum = t.getBlockEntity(shop.head(), DieDrumEntity.class);
        var orders = List.of(new KitOrder(Items.HOPPER, 2), new KitOrder(Items.CHEST_MINECART, 2));
        var store = shop.store();
        store.setItem(0, new ItemStack(IRON_PLATE.get(), 8));
        store.setItem(1, new ItemStack(STEEL_PLATE.get()));
        store.setItem(2, new ItemStack(MACHINE_CASING.get(), 3));
        store.setItem(3, new ItemStack(PRECISION_BEARING.get(), 4));
        store.setItem(4, new ItemStack(SHAFT_ITEM.get(), 2));
        store.setItem(5, new ItemStack(Items.BIRCH_PLANKS, 2));
        store.setItem(6, new ItemStack(Items.MANGROVE_PLANKS, 2));
        shop.energize(t);
        drum.mount(level, new KitDocketItem.Bill(orders));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(drum.phase() == DieDrumEntity.Phase.DONE,
                "Cut two hoppers and two chest minecarts")).thenExecute(() -> {
            for (var order : orders)
                t.assertValueEqual(shop.out().countItem(order.item()), order.target(), "Physical shipment");
            t.assertTrue(store.isEmpty(), "No unbilled stock remains");
            int remaining = EnergyBuffer.storedJ(level, t.absolutePos(shop.power()), t.getBlockState(shop.power()));
            t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - remaining,
                    3 * JigTableEntity.WORK_J, "One hopper batch and two cart cycles");
            var worker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "freight"));
            var box = new ItemStack(SITE_CASE.get());
            var bag = worker.getInventory();
            var slots = worker.inventoryMenu.slots.stream().filter(s -> s.container == bag
                    && (s.getContainerSlot() == 0 || s.getContainerSlot() == 1)).toList();
            for (int i = 0; i < shop.out().getContainerSize(); i++) {
                if (!shop.out().getItem(i).is(Items.CHEST_MINECART)) continue;
                var cart = shop.out().removeItemNoUpdate(i);
                t.assertValueEqual(cart.getCount(), 1, "Each shipping slot holds a single cart");
                bag.setItem(slots.getFirst().getContainerSlot(), cart);
                t.assertTrue(SITE_CASE.get().overrideStackedOnOther(box, slots.getFirst(),
                        ClickAction.SECONDARY, worker) && slots.getFirst().getItem().isEmpty(), "Pack a real cart");
            }
            t.assertValueEqual(SiteCaseItem.filled(box), 2, "Two carts in the parts case");
            for (int i : List.of(0, 1)) {
                t.assertTrue(SITE_CASE.get().overrideStackedOnOther(box, slots.get(i),
                        ClickAction.SECONDARY, worker), "Unpack the next legal stack");
                t.assertTrue(slots.get(i).getItem().is(Items.CHEST_MINECART) && slots.get(i).getItem().getCount() == 1
                        && SiteCaseItem.filled(box) == 1 - i, "No cart lost, duplicated or merged");
            }
        }).thenSucceed();
    }

    private static void thermalEquipment(GameTestHelper t) {
        var level=t.getLevel();
        var station=shop(t);
        var drum=t.getBlockEntity(station.head(),DieDrumEntity.class);
        var stock=station.store();
        var orders=KitOrder.forEquipment(Map.of(STEAM_HEADER_ITEM.get(),1,CONDENSER_DRAIN_ITEM.get(),2));
        t.assertValueEqual(orders.size(),2,"thermal plates belong to the order book");
        t.assertTrue(orders.stream().allMatch(o->JigPattern.find(level,o.item(),null)!=null),"both real layouts are available");
        stock.setItem(0,new ItemStack(PLANT_FRAME_ITEM.get(),4));
        stock.setItem(1,new ItemStack(COPPER_STRIP.get(),2));
        stock.setItem(2,new ItemStack(STEEL_PLATE.get(),2));
        stock.setItem(3,new ItemStack(STEAM_DUCT_ITEM.get()));
        // Commission the factory after its licensed technology; this
        // fixture supplies the research receipts, not the product or its cuts.
        var book=ResearchLedger.get(level);
        if(!ResearchLedger.has(level,"recovery")){
            t.assertTrue(book.select(book.snapshot(level).revision(),ResearchNetwork.Action.PLAN,"recovery"),"actual research route");
            int safety=0;
            while(!ResearchLedger.has(level,"recovery") && safety++<2000){
                var sample=book.request();
                t.assertTrue(sample!=null && book.complete(level,sample),"accepted research fixture receipt");
            }
        }
        t.assertTrue(ResearchLedger.has(level,"recovery"),"licensed thermal module manufacturing");
        station.energize(t);
        var worker=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"steamworks-restock"));
        drum.restock(level,worker,new KitDocketItem.Bill(orders));
        t.assertTrue(drum.restocking(),"real output barrel is the stock floor");
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(station.out().countItem(STEAM_HEADER_ITEM.get()),1,"steel manifold is actually manufactured"))
                .thenExecute(()->{
                    t.assertTrue(station.out().countItem(CONDENSER_DRAIN_ITEM.get())==0
                            && stock.countItem(PLANT_FRAME_ITEM.get())==2 && stock.countItem(COPPER_STRIP.get())==2,
                            "no pipe so a second job cannot charge the remaining parts");
                    stock.setItem(4,new ItemStack(FLUID_PIPE_ITEM.get()));
                }).thenWaitUntil(()->t.assertValueEqual(station.out().countItem(CONDENSER_DRAIN_ITEM.get()),2,"real condenser drain recipe makes two"))
                .thenExecute(()->{
                    t.assertTrue(stock.isEmpty(),"exact parts paid, not template copies");
                    int rest=EnergyBuffer.storedJ(level,t.absolutePos(station.power()),t.getBlockState(station.power()));
                    t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY-rest,
                            2*JigTableEntity.WORK_J,"no paid staging without manufacturing");
                    System.out.println("FACTORY_MAKES_OWN_PARTS one steam manifold and two coolant drains from physical workshop stock");
                }).thenSucceed();
    }

    private static void railway(GameTestHelper t) {
        var level = t.getLevel();
        var shop = shop(t);
        var drum = t.getBlockEntity(shop.head(), DieDrumEntity.class);
        var orders = List.of(new KitOrder(Items.RAIL, 16), new KitOrder(Items.POWERED_RAIL, 4),
                new KitOrder(Items.DETECTOR_RAIL, 2));
        for (var order : orders) {
            t.assertTrue(order.equals(KitOrder.parse(order.button())), "Order catalogue round trip");
            var plan = PickSheet.find(level, order.item(), order.target());
            t.assertTrue(plan != null && plan.copies() == 1 && plan.result() == order.target(), "One shop drawing per row");
        }
        var ordinary = level.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE,
                Identifier.withDefaultNamespace("rail"))).orElseThrow();
        t.assertTrue(PickSheet.inspect(ordinary, Items.RAIL, 1) == null
                && JigPattern.find(level, Items.ACTIVATOR_RAIL, null) == null,
                "Neither the vanilla drawing nor other rails may withdraw from bins");
        var store = shop.store();
        store.setItem(0, new ItemStack(STEEL_PLATE.get(), 4));
        store.setItem(1, new ItemStack(Items.SPRUCE_PLANKS, 2));
        // The finished lot itself supplies the two retrofit dies. Reach
        // across the press to the outlet, with no staged vanilla rails.
        var arm = shop.jig().above();
        t.setBlock(arm, KitTrussBlock.frame(level, t.absolutePos(arm), KITTING_RAIL.get().defaultBlockState()));
        t.setBlock(arm.east(), KitTrussBlock.frame(level, t.absolutePos(arm.east()), STOCK_GRIP.get().defaultBlockState()));
        store.setItem(2, new ItemStack(COPPER_WIRE.get()));
        store.setItem(3, new ItemStack(INDUCTION_SPECIMEN.get()));
        store.setItem(4, new ItemStack(Items.REDSTONE, 2));
        store.setItem(5, new ItemStack(CONTROL_CIRCUIT.get()));
        shop.energize(t);
        drum.mount(level, new KitDocketItem.Bill(orders));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(drum.phase() == DieDrumEntity.Phase.DONE,
                "Cycle rail, powered rail and detector dies")).thenExecute(() -> {
            t.assertValueEqual(shop.out().countItem(Items.RAIL), 10, "Leave the other ten rails on the shelf");
            t.assertValueEqual(shop.out().countItem(Items.POWERED_RAIL), 4, "Convert four rails for traction");
            t.assertValueEqual(shop.out().countItem(Items.DETECTOR_RAIL), 2, "Fit two more rails with detectors");
            t.assertTrue(store.isEmpty(), "Only the three drawings' exact stock was consumed");
            int remaining = EnergyBuffer.storedJ(level, t.absolutePos(shop.power()), t.getBlockState(shop.power()));
            t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - remaining,
                    3 * JigTableEntity.WORK_J, "One powered cut per rail type");
        }).thenSucceed();
    }

    private static void compete(GameTestHelper t) {
        var level = t.getLevel();
        var shop = shop(t);
        var power = shop.power();
        var head = shop.head();
        var jig = shop.jig();
        var store = shop.store();
        var out = shop.out();
        store.setItem(0, new ItemStack(IRON_PLATE.get()));
        store.setItem(1, new ItemStack(Items.COPPER_INGOT, 3));
        store.setItem(2, new ItemStack(Items.OAK_PLANKS, 3));
        store.setItem(3, new ItemStack(SHAFT_ITEM.get(), 2));
        var drum = t.getBlockEntity(head, DieDrumEntity.class);
        var table = t.getBlockEntity(jig, JigTableEntity.class);
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "stock-user"));
        var cable = POWER_CABLE_ITEM.get();
        var belt = BELT_ITEM.get();
        var bill = new KitDocketItem.Bill(List.of(new KitOrder(cable, 8), new KitOrder(belt, 6)));
        drum.restock(level, actor, bill);
        t.assertTrue(drum.restocking(), "Mounted the stock roll");
        t.startSequence().thenWaitUntil(() -> t.assertTrue(table.product() == cable && drum.controls(table),
                "Cable order is signed before the next withdrawal")).thenExecute(() -> {
            t.assertTrue(store.removeItem(0, 1).is(IRON_PLATE.get()), "A second workshop took the plate");
        }).thenWaitUntil(() -> t.assertTrue(table.phase() == JigTableEntity.Phase.DEFERRED,
                "Pass an empty, unpowered fixture back to the drum")).thenExecute(() -> {
            t.assertTrue(table.signal() == 0 && table.dialFilled() == 0 && drum.controls(table),
                    "No completion or manufactured inventory on defer");
            shop.energize(t);
        }).thenWaitUntil(() -> t.assertTrue(out.countItem(belt) == 6 && drum.phase() == DieDrumEntity.Phase.DRY,
                "Skip an unavailable row while keeping it on the roll")).thenExecute(() -> {
            t.assertTrue(store.countItem(Items.COPPER_INGOT) == 2 && out.countItem(cable) == 0,
                    "Unfilled row did not spend copper");
            store.setItem(0, new ItemStack(IRON_PLATE.get()));
        }).thenWaitUntil(() -> t.assertTrue(drum.phase() == DieDrumEntity.Phase.READY, "Both floors covered"))
                .thenExecute(() -> {
                    int remaining = EnergyBuffer.storedJ(level, t.absolutePos(power), t.getBlockState(power));
                    t.assertTrue(out.countItem(cable) == 8 && out.countItem(belt) == 6 && store.isEmpty(),
                            "One batch of each product");
                    t.assertValueEqual(Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY - remaining,
                            2 * JigTableEntity.WORK_J, "No power charged on a failed pick");
                }).thenSucceed();
    }

    private static void resume(GameTestHelper t) {
        var level = t.getLevel();
        var old = new BlockPos(3, 1, 1);
        var current = old.south(2);
        var stale = old.south(4);
        var bill = new KitDocketItem.Bill(List.of(new KitOrder(BELT_ITEM.get(), 1), new KitOrder(SPLITTER_ITEM.get(), 1)));
        for (var pos : List.of(old, current, stale)) {
            var bed = pos.south();
            t.setBlock(bed, JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
            t.setBlock(bed.east(), Blocks.BARREL);
            var store = t.getBlockEntity(bed.east(), BarrelBlockEntity.class);
            store.setItem(0, new ItemStack(BELT_ITEM.get()));
            store.setItem(1, new ItemStack(SPLITTER_ITEM.get()));
            t.setBlock(pos, DIE_DRUM.get().defaultBlockState().setValue(DieDrumBlock.FACING, SOUTH));
            t.getBlockEntity(pos, DieDrumEntity.class).mount(level, bill);
        }
        t.runAfterDelay(27, () -> {
            reload(t, old, true, false);
            reload(t, old, false, false);
            reload(t, current, false, false);
            reload(t, stale, true, true);
        });
        t.runAfterDelay(63, () -> {
            var inherited = t.getBlockEntity(old, DieDrumEntity.class);
            t.assertTrue(inherited.phase() == DieDrumEntity.Phase.DONE, "Old machine finished its own queue");
            t.assertTrue(t.getBlockEntity(stale, DieDrumEntity.class).phase() == DieDrumEntity.Phase.LOST,
                    "A head on the wrong machine cannot inherit");
            t.assertTrue(t.getBlockEntity(current, DieDrumEntity.class).phase() == DieDrumEntity.Phase.RESEARCH,
                    "Modern sheets still require the next technology after a save");
            inherited.mount(level, new KitDocketItem.Bill(List.of(new KitOrder(ELECTRIC_MOTOR_ITEM.get(), 1))));
        });
        t.runAfterDelay(96, () -> {
            t.assertTrue(t.getBlockEntity(old, DieDrumEntity.class).phase() == DieDrumEntity.Phase.RESEARCH,
                    "A new docket cannot reuse an old ticket");
            t.assertTrue(Manufacturing.missing(level, SPLITTER_ITEM.get()) != null, "No global unlock");
            t.succeed();
        });
    }
}
