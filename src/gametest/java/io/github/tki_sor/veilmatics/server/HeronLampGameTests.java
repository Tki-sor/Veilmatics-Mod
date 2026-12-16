package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import static io.github.tki_sor.veilmatics.server.HeronLampBlock.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The signal is only a transport of the receiving berth's comparator value.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class HeronLampGameTests {
    private static final Identifier LIFT = id("heron_at_rail"), TURN = id("heron_plan");
    private static final BlockPos SEAT = new BlockPos(5, 0, 5), LAMP = SEAT.above(3).east();

    private HeronLampGameTests() {}

    private static Identifier id(String test) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, test);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, reg -> {
            reg.register(LIFT, HeronLampGameTests::inspect);
            reg.register(TURN, HeronLampGameTests::turn);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        for (var name : List.of(LIFT, TURN)) {
            var data = new TestData<>(event.registerEnvironment(name), id("workshop_test"), 115, 0, true);
            event.registerTest(name, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, name), data));
        }
    }

    private static BlockState outboard() {
        return HERON_LAMP.get().defaultBlockState().setValue(FACING, WEST).setValue(AIM, OUTBOARD);
    }

    private static void read(GameTestHelper t, int desired) {
        BlockState live = t.getBlockState(LAMP);
        t.assertValueEqual(live.getValue(GAUGE).intValue(), desired, "Semaphore");
        int actual = live.getAnalogOutputSignal(t.getLevel(), t.absolutePos(LAMP), EAST);
        t.assertValueEqual(actual, desired == BLIND ? 0 : desired, "Upper comparator follows the receiver");
    }

    private static void inspect(GameTestHelper t) {
        t.setBlock(SEAT, WEIGH_PAN.get());
        var pan = t.getBlockEntity(SEAT, WeighPanEntity.class);
        t.assertTrue(pan.setLimit(4), "Set a four-part load");
        t.setBlock(SEAT.above(2), CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, NORTH.getAxis()));
        t.setBlock(SEAT.above(3), CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, NORTH.getAxis()));
        t.setBlock(LAMP, outboard());
        t.runAfterDelay(12, () -> {
            read(t, 0);
            pan.setItem(0, new ItemStack(TRANSFER_TRAY_ITEM.get(), 2));
        });
        t.runAfterDelay(24, () -> {
            read(t, 8);
            t.setBlock(SEAT.above(), Blocks.STONE);
            pan.setItem(0, new ItemStack(TRANSFER_TRAY_ITEM.get(), 4));
        });
        t.runAfterDelay(36, () -> {
            read(t, BLIND);
            t.setBlock(SEAT.above(), Blocks.AIR);
        });
        t.runAfterDelay(48, () -> {
            read(t, 15);
            t.assertValueEqual(pan.getItem(0).getCount(), 4, "A signal never pays itself with cargo");
            t.assertTrue(pan.setLimit(8), "Move the upper rail");
        });
        t.runAfterDelay(60, () -> {
            read(t, 8);
            pan.removeItem(0, 4);
        });
        t.runAfterDelay(72, () -> {
            read(t, 0);
            t.setBlock(SEAT, Blocks.AIR);
        });
        t.runAfterDelay(84, () -> {
            read(t, BLIND);
            t.succeed();
        });
    }

    private static void turn(GameTestHelper t) {
        var level = t.getLevel();
        var helper = new StructureModules();
        var live = outboard().setValue(GAUGE, 15).setValue(MOUNT, AttachFace.WALL);
        t.assertTrue(helper.matches(live), "Count the lamp exactly once on the drawing");
        var shell = helper.rotate(helper.shell(live), Rotation.CLOCKWISE_90);
        t.assertTrue(shell.getValue(FACING) == NORTH && shell.getValue(MOUNT) == AttachFace.WALL
                && shell.getValue(AIM) == OUTBOARD && shell.getValue(GAUGE) == BLIND, "Rotate the casing, not the stock");
        var below = LAMP.below(2);
        var next = below.north();
        t.setBlock(LAMP.south(), PIER_COLUMN.get());
        t.setBlock(below, WORKS_CRATE.get());
        var barrel = (Container) level.getBlockEntity(t.absolutePos(below));
        barrel.setItem(0, new ItemStack(Items.COPPER_INGOT, 32));
        t.setBlock(next, TRANSFER_TRAY.get());
        var tray = (Container) level.getBlockEntity(t.absolutePos(next));
        tray.setItem(0, new ItemStack(Items.GOLD_INGOT, 64));
        t.setBlock(LAMP, shell);
        t.runAfterDelay(13, () -> {
            read(t, t.getBlockState(next).getAnalogOutputSignal(level, t.absolutePos(next), UP));
            var support = t.getBlockState(LAMP.south());
            t.assertTrue(support.getValue(BlockStateProperties.NORTH), "The pier grows its arm under the wall socket");
            int plate = observe(level, t.absolutePos(LAMP), shell.setValue(AIM, PLUMB));
            t.assertValueEqual(plate, 1, "Shift the mirror, not the cargo");
            t.assertValueEqual(observe(level, t.absolutePos(LAMP), shell.setValue(AIM, FOLDED)), BLIND, "No reading in work-light mode");
            t.assertTrue(barrel.getItem(0).getCount() == 32 && tray.getItem(0).getCount() == 64, "No cargo was transferred");
            t.succeed();
        });
    }
}
