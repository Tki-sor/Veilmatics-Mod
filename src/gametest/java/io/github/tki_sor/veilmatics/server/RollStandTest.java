package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.core.BlockPos;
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

/// The real belt remains the only work buffer through both passes.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class RollStandTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "cold_roll");
    private static final Identifier SITE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");

    private RollStandTest() {}

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, RollStandTest::check));
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), SITE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper t) {
        var level = t.getLevel();
        var bed = new BlockPos(3, 2, 5);
        var west = bed.west();
        var east = bed.east(2);
        BlockPos cap = bed.above(), die = cap.east();
        var hold = cap.above();
        BlockPos cellA = cap.north(2), cellB = die.north(2);
        var spur = bed.south(3);
        var copper = spur.above();
        var cellC = copper.south(2);

        var input = bin(t, west);
        var stock = bin(t, east);
        var coilIn = bin(t, spur.west());
        var coilOut = bin(t, spur.east());
        for (int i = 0; i < stock.getContainerSize(); i++) stock.setItem(i, new ItemStack(Items.STONE, 64));
        var eastbound = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.EAST);
        var stand = ROLL_STAND.get().defaultBlockState();
        t.setBlock(bed, eastbound);
        t.setBlock(bed.east(), eastbound);
        t.setBlock(spur, eastbound.setValue(TransportBlock.UPGRADED, true));
        var rough = RollStandBlock.align(level, t.absolutePos(cap), stand);
        t.assertTrue(rough != null && !rough.getValue(RollStandBlock.FINISH), "A on an unmodified belt");
        tooling(t, t.absolutePos(bed));
        var fine = RollStandBlock.align(level, t.absolutePos(die), stand);
        t.assertTrue(fine != null && fine.getValue(RollStandBlock.FINISH), "B follows A");
        t.assertTrue(level.getBlockState(t.absolutePos(die)) == fine, "Pair and hand placement agree");
        t.setBlock(copper, rough);
        t.setBlock(hold, Blocks.REDSTONE_BLOCK);
        var cell = POWER_ACCUMULATOR.get().defaultBlockState();
        t.setBlock(cellA, cell.setValue(PowerAccumulatorBlock.FACING, Direction.SOUTH));
        t.setBlock(cellB, cell.setValue(PowerAccumulatorBlock.FACING, Direction.SOUTH));
        t.setBlock(cellC, cell.setValue(PowerAccumulatorBlock.FACING, Direction.NORTH));
        charge(t, cellA, 28_000);
        charge(t, cellB, 28_000);
        charge(t, cellC, 713);
        input.setItem(0, new ItemStack(Items.IRON_INGOT));
        coilIn.setItem(0, new ItemStack(Items.COPPER_INGOT));
        forecast(t, t.absolutePos(bed), t.absolutePos(spur));

        t.runAfterDelay(32, () -> {
            t.assertTrue(energy(t, cellA) == 28_000 && energy(t, cap) == 0, "Braked die did not draw");
            t.assertTrue(held(t, bed).is(Items.IRON_INGOT), "The original ingot stays on the braked belt");
            t.assertTrue(held(t, spur).is(Items.COPPER_INGOT) && coilOut.isEmpty(), "Unfinished strip cannot depart");
            t.assertTrue(energy(t, cellC) == 0 && energy(t, copper) == 713, "Partial 713 J remain in the spindle");
            t.setBlock(hold, Blocks.AIR);
            charge(t, cellC, 1300);
        });
        var label = new ItemStack(Items.COPPER_INGOT);
        label.set(DataComponents.CUSTOM_NAME, Component.literal("Keep this winding"));
        t.runAfterDelay(75, () -> {
            t.assertTrue(coilOut.countItem(COPPER_STRIP.get()) == 1 && energy(t, cellC) == 1013,
                    "Exactly 287 J more for the single strip");
            coilIn.setItem(0, label.copy());
            t.assertTrue(held(t, bed.east()).is(IRON_PLATE.get()), "Two adjacent dies; finished sheet at the blocked exit");
            t.assertTrue(WorkshopMeter.read(level, t.absolutePos(cap)).items() == 1
                    && WorkshopMeter.read(level, t.absolutePos(die)).items() == 1, "One real stroke in each stand's ledger");
        });
        t.runAfterDelay(116, () -> {
            t.assertTrue(held(t, bed.east()).is(IRON_PLATE.get()) && energy(t, cellA) == 27_000
                    && energy(t, cellB) == 27_000, "A backed-up finished sheet does not engage the rolls again");
            t.assertTrue(energy(t, cap) + energy(t, die) + energy(t, copper) == 0, "No outstanding credit");
            stock.clearContent();
        });
        t.runAfterDelay(150, () -> {
            t.assertTrue(input.isEmpty() && held(t, bed).isEmpty() && held(t, bed.east()).isEmpty()
                    && stock.countItem(IRON_PLATE.get()) == 1 && stock.countItem(IRON_BLANK.get()) == 0,
                    "One ingot became one finished plate, without a hidden output slot");
            t.assertTrue(coilIn.isEmpty() && held(t, spur).isEmpty() && coilOut.countItem(COPPER_STRIP.get()) == 1
                    && coilOut.countItem(Items.COPPER_INGOT) == 1 && ItemStack.isSameItemSameComponents(
                    coilOut.getItem(1), label) && energy(t, cellC) == 1013, "Named copper passed through intact");
            t.succeed();
        });
    }

    private static RollPermit.Reply fit(FakePlayer worker, RollPermit.Pair plan, long token) {
        worker.tickCount += 3;
        return RollPermit.process(worker, new RollPermit.Ask(worker.tickCount, plan.inlet(), plan.seal(), token));
    }

    private static void tooling(GameTestHelper t, BlockPos bed) {
        var level = t.getLevel();
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "millwright"));
        actor.setPos(Vec3.atBottomCenterOf(bed.north()));
        var reach = actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        WorkshopReach.update(reach, true);
        try {
            var lane = level.getBlockState(bed);
            var row = bed.north(3);
            level.setBlockAndUpdate(row.west(), Blocks.BARREL.defaultBlockState());
            for (int step = 0; step < 3; step++) level.setBlockAndUpdate(row.east(step), lane);
            var bag = actor.getInventory();
            var item = ROLL_STAND_ITEM.get();
            bag.setItem(0, new ItemStack(item));
            var compact = RollPermit.survey(level, bed, false);
            var spaced = RollPermit.survey(level, row, true);
            t.assertTrue(compact.fits() && compact.plates() == 50 && compact.watts() == 4000
                    && spaced.fits() && spaced.plates() == 75 && spaced.watts() == 4000,
                    "Leaving the first belt for pickup removes the third stroke");
            var missing = fit(actor, compact, 0);
            t.assertTrue(missing.issue() == ModuleIssue.STOCK && missing.missing() == 1 && missing.ticket() == 0,
                    "Do not build just the first pass");
            bag.setItem(12, new ItemStack(item, 5));
            var quote = fit(actor, compact, 0);
            t.assertTrue(quote.issue() == ModuleIssue.CLEAR && quote.ticket() > 0, "A and B can be fitted together");
            t.assertValueEqual(fit(actor, spaced, quote.ticket()).issue(), ModuleIssue.CHANGED, "Cannot transfer a quote");
            t.assertValueEqual(fit(actor, compact, quote.ticket()).issue(), ModuleIssue.EXPIRED, "No second spend");
            quote = fit(actor, compact, 0);
            level.setBlockAndUpdate(bed.east().above(), Blocks.STONE.defaultBlockState());
            t.assertValueEqual(fit(actor, compact, quote.ticket()).issue(), ModuleIssue.CHANGED, "New obstruction");
            t.assertTrue(level.isEmptyBlock(bed.above()) && bag.countItem(item) == 6, "Kept the whole order");
            level.setBlockAndUpdate(bed.east().above(), Blocks.AIR.defaultBlockState());

            bag.setItem(0, new ItemStack(item, 6));
            bag.setItem(12, ItemStack.EMPTY);
            quote = fit(actor, spaced, 0);
            t.assertValueEqual(fit(actor, spaced, quote.ticket()).issue(), ModuleIssue.CLEAR, "Mount past intake");
            t.assertTrue(level.isEmptyBlock(row.above()) && bag.countItem(item) == 4, "No hidden third stand");
            var kept = level.getBlockEntity(row.above().east());
            level.setBlockAndUpdate(row.above().east(2), Blocks.AIR.defaultBlockState());
            var repair = RollPermit.survey(level, row, true);
            t.assertTrue(repair.cost() == 1 && repair.rough().fit() == RollPermit.Fit.KEEP, "Reuse one pass");
            quote = fit(actor, repair, 0);
            t.assertValueEqual(fit(actor, repair, quote.ticket()).issue(), ModuleIssue.CLEAR, "Refit only B");
            t.assertTrue(level.getBlockEntity(row.above().east()) == kept && bag.countItem(item) == 3,
                    "No replacement or duplicate charge for A");
            quote = fit(actor, compact, 0);
            var floor=bed.east().below();
            level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            t.assertValueEqual(fit(actor, compact, quote.ticket()).issue(),ModuleIssue.CHANGED,"A filled roll well invalidates the reviewed pair");
            t.assertTrue(level.isEmptyBlock(bed.above())&&bag.countItem(item)==3,"The rejected well doesn't leave a partial stand or spend parts");
            level.setBlockAndUpdate(floor,Blocks.AIR.defaultBlockState());
            quote = fit(actor, compact, 0);
            t.assertValueEqual(fit(actor, compact, quote.ticket()).issue(), ModuleIssue.CLEAR, "Mount at intake");
            t.assertTrue(bag.countItem(item) == 1 && level.getBlockState(bed.above()) == compact.stand(0)
                    && level.getBlockState(bed.above().east()) == compact.stand(1), "The order matches both dies");
            level.removeBlock(row.above().east(),false);
            level.removeBlock(row.above().east(2),false);
        } finally {
            WorkshopReach.update(reach, false);
        }
    }

    private static void forecast(GameTestHelper t, BlockPos iron, BlockPos copper) {
        var level = t.getLevel();
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "drawbench"));
        actor.setPos(Vec3.atBottomCenterOf(iron.west(2)));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        var first = iron.west();
        var last = copper.east(2).above();
        var unmarked = ModuleDrawing.capture(actor, first, last);
        t.assertTrue(unmarked.rollers.isEmpty() && unmarked.rated.size() == 1,
                "An open roughing pass never guesses the contents of full storage");
        var inlet = (TransportBlockEntity) level.getBlockEntity(iron);
        var strip = (TransportBlockEntity) level.getBlockEntity(copper);
        inlet.toggleIntakeMark(level, new ItemStack(Items.IRON_INGOT));
        strip.toggleIntakeMark(level, new ItemStack(Items.COPPER_INGOT));
        var stamped = ModuleDrawing.capture(actor, last, first);
        var lines = ModuleForecast.evaluate(level, stamped);
        t.assertTrue(lines.size() == 3 && stamped.drawWatts == 7_000,
                "Two regular stands and one fast stand reserve exactly 2 + 2 + 3 kW");
        for (var line : lines) {
            boolean winding = line.itemId() == Item.getId(COPPER_STRIP.get());
            t.assertTrue(line.ratedMilli() == (winding ? 150_000 : 75_000)
                    && line.ceilingMilli() == (winding ? 100_000 : 50_000),
                    "Two overlapping work beats plus one pickup only on the first belt: " + line);
            t.assertTrue(stamped.parts.get(line.limiting()).offset().equals((winding ? copper : iron).subtract(last)),
                    "Both consecutive passes identify the intake that actually meters the supply");
        }
        t.assertTrue(stamped.rated.keySet().containsAll(java.util.List.of(Item.getId(IRON_BLANK.get()),
                Item.getId(IRON_PLATE.get()), Item.getId(COPPER_STRIP.get()))), "Three actual products");
        inlet.toggleIntakeMark(level, new ItemStack(Items.IRON_INGOT));
        strip.toggleIntakeMark(level, new ItemStack(Items.COPPER_INGOT));
    }

    private static BarrelBlockEntity bin(GameTestHelper t, BlockPos pos) {
        t.setBlock(pos, Blocks.BARREL);
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static ItemStack held(GameTestHelper t, BlockPos pos) {
        return t.getBlockEntity(pos, TransportBlockEntity.class).cargo();
    }

    private static int energy(GameTestHelper t, BlockPos pos) {
        var level = t.getLevel();
        var source = t.absolutePos(pos);
        return EnergyBuffer.storedJ(level, source, level.getBlockState(source));
    }

    private static void charge(GameTestHelper t, BlockPos pos, int amountJ) {
        ServerLevel level = t.getLevel();
        var source = t.absolutePos(pos);
        t.assertTrue(EnergyBuffer.storeJ(level, source, level.getBlockState(source), amountJ), "Cell credit");
    }
}
