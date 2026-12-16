package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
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
        var bed = new BlockPos(3, 1, 3);
        var west = bed.west();
        var east = bed.east(2);
        BlockPos cap = bed.above(), die = cap.east();
        var hold = cap.above();
        BlockPos cellA = cap.north(), cellB = die.north();
        var spur = bed.south(2);
        var copper = spur.above();
        var cellC = copper.south();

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
        t.setBlock(cap, rough);
        var fine = RollStandBlock.align(level, t.absolutePos(die), stand);
        t.assertTrue(fine != null && fine.getValue(RollStandBlock.FINISH), "B follows A");
        t.setBlock(die, fine);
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
