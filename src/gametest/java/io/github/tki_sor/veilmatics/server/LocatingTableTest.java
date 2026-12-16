package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The valley fixture is the playable line, not a special simplified copy.
/// The reference test feeds the same real recipe without a supply bottleneck.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class LocatingTableTest {
    private static final Identifier WING = id("fitting_wing");
    private static final Identifier RESUME = id("fitting_resume");
    private static final Identifier SPEED = id("fitting_pipeline");
    private static final Identifier LIP = id("fitting_exit");
    private static final BlockPos BED = new BlockPos(6, 2, 5);
    private static final BlockPos SOURCE = BED.west(2).below();
    private static final int INITIAL = Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY;

    private LocatingTableTest() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(RESUME, LocatingTableTest::resume);
            registry.register(WING, LocatingTableTest::valley);
            registry.register(SPEED, LocatingTableTest::pipeline);
            registry.register(LIP, LocatingTableTest::lip);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        for (var test : List.of(WING, SPEED, RESUME, LIP)) {
            var data = new TestData<>(event.registerEnvironment(test), id("workshop_test"), 540, 0, true);
            event.registerTest(test, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, test), data));
        }
    }

    private static int bank(GameTestHelper test) {
        return EnergyBuffer.storedJ(test.getLevel(), test.absolutePos(SOURCE), test.getBlockState(SOURCE));
    }

    private static void assemble(GameTestHelper test, int sets) {
        FittingWing.place(test.getLevel(), test.absolutePos(BED), sets);
        test.setBlock(SOURCE, POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, EAST)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY));
        test.assertTrue(EnergyBuffer.storeJ(test.getLevel(), test.absolutePos(SOURCE),
                test.getBlockState(SOURCE), INITIAL), "Precharge isolated line");
        test.assertTrue(jig(test).product() == TRANSFER_TRAY_ITEM.get(), "Set a real transfer tray die");
        test.assertTrue(LocatorTableEntity.aheadOf(test.getLevel(), jig(test)) == bed(test), "Pair by actual ports");
    }

    private static JigTableEntity jig(GameTestHelper test) {
        return test.getBlockEntity(BED.east(), JigTableEntity.class);
    }

    private static PickerArmEntity arm(GameTestHelper test) {
        return test.getBlockEntity(BED.west(), PickerArmEntity.class);
    }

    private static LocatorTableEntity bed(GameTestHelper test) {
        return test.getBlockEntity(BED, LocatorTableEntity.class);
    }

    private static Container stock(GameTestHelper test, BlockPos pos) {
        return (Container) test.getLevel().getBlockEntity(test.absolutePos(pos));
    }

    private static String state(GameTestHelper test) {
        return bed(test).phase() + "/" + jig(test).phase() + "/" + arm(test).phase()
                + " J=" + bank(test) + " upstream=" + bed(test).charge() + " downstream=" + jig(test).charge();
    }

    /// Count the actual belt payload, both tables, the boxes, the real
    /// gripper and the downstream slide. Display silhouettes do not count.
    private static void balance(GameTestHelper test, Item item, int initial, int perSet) {
        int total = 0;
        for (var pos : List.of(BED.west(3), BED.north(3), BED.south(3), BED, BED.east()))
            total += stock(test, pos).countItem(item);
        for (var pos : List.of(BED.west(2), BED.north(), BED.north(2), BED.south(), BED.south(2))) {
            var stack = test.getBlockEntity(pos, TransportBlockEntity.class).cargo();
            if (stack.is(item)) total += stack.getCount();
        }
        if (item == IRON_PLATE.get() && arm(test).output() == 8) total++;
        int ready = stock(test, BED.east(2)).countItem(TRANSFER_TRAY_ITEM.get()) + jig(test).slide();
        test.assertValueEqual(ready % 2, 0, "Whole two-tray craft");
        test.assertValueEqual(total + ready / 2 * perSet, initial, item + ": " + state(test));
    }

    private static void reload(GameTestHelper test, BlockPos pos) {
        var world = test.getLevel();
        var real = test.absolutePos(pos);
        var registry = world.registryAccess();
        var old = world.getBlockEntity(real);
        var loaded = BlockEntity.loadStatic(real, test.getBlockState(pos), old.saveWithFullMetadata(registry), registry);
        test.assertTrue(loaded != null, "Reload fixture");
        world.removeBlockEntity(real);
        world.setBlockEntity(loaded);
    }

    /// Recover during both paid stages. A queued neighbour update may
    /// wake both tables on the same tick as the newly loaded chunk.
    private static void resume(GameTestHelper test) {
        assemble(test, 0);
        fill(test, bed(test));
        fill(test, bed(test));
        var output = stock(test, BED.east(2));
        var time = test.startSequence();
        long[] handoffs = { -1, -1 }, deliveries = { -1, -1 };
        for (int step = 1; step <= 75; step++) {
            time.thenExecuteAfter(1, () -> {
                long now = test.getLevel().getGameTime();
                if (now == bed(test).handedAt()) handoffs[handoffs[0] < 0 ? 0 : 1] = now;
                if (now == jig(test).stamp()) deliveries[deliveries[0] < 0 ? 0 : 1] = now;
                if (handoffs[0] >= 0 && now == handoffs[0] + 2) {
                    var old = bank(test);
                    reload(test, BED);
                    reload(test, BED.east());
                    jig(test).step(test.getLevel());
                    test.assertValueEqual(bank(test), old, "No second charge in one paid window");
                    test.assertValueEqual(jig(test).transferred(), handoffs[0], "Continue the slide, do not skip or repeat it");
                    test.assertValueEqual(bed(test).handedAt(), handoffs[0], "Both ends show the same transfer");
                }
                if (deliveries[0] >= 0 && now == deliveries[0] + 2) {
                    var old = bank(test);
                    reload(test, BED.east());
                    jig(test).step(test.getLevel());
                    test.assertValueEqual(bank(test), old, "An overlapping delivery and handoff cannot unlock a new debit");
                    test.assertValueEqual(jig(test).stamp(), deliveries[0], "Observe one release and return");
                    test.assertValueEqual(output.countItem(TRANSFER_TRAY_ITEM.get()), 2, "Do not repeat a delivery");
                }
            });
        }
        time.thenExecute(() -> {
            test.assertTrue(handoffs[0] >= 0 && handoffs[1] == deliveries[0], "Pipeline overlaps on the same tick");
            test.assertValueEqual(deliveries[0] - handoffs[0], 20L, "Full finishing work after rejoin");
            test.assertValueEqual(deliveries[1] - handoffs[1], 20L, "Full second finishing stroke");
            test.assertValueEqual(output.countItem(TRANSFER_TRAY_ITEM.get()), 4, state(test));
            test.assertValueEqual(INITIAL - bank(test), 2 * JigTableEntity.WORK_J, "No replay");
        }).thenSucceed();
    }

    private static void valley(GameTestHelper test) {
        int n = 4;
        assemble(test, n);
        test.setBlock(BED.west(3), Blocks.BARREL);
        stock(test, BED.west(3)).setItem(0, new ItemStack(IRON_PLATE.get(), n * 2));
        test.setBlock(BED.west(2), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST));
        var out = stock(test, BED.east(2));
        for (int i = 0; i < out.getContainerSize(); i++) out.setItem(i, new ItemStack(Items.BRICK, 64));
        var sequence = test.startSequence();
        boolean[] restored = new boolean[3];
        for (int tick = 1; tick <= 460; tick++) {
            int t = tick;
            sequence.thenExecuteAfter(1, () -> {
                balance(test, IRON_PLATE.get(), n * 2, 2);
                balance(test, Items.COPPER_INGOT, n * 2, 2);
                balance(test, SHAFT_ITEM.get(), n, 1);
                if (!restored[0] && arm(test).output() == 8) {
                    reload(test, BED.west());
                    restored[0] = true;
                }
                if (t == 120) {
                    test.assertValueEqual(bed(test).charge() + jig(test).charge(), 0, "Full store: no press work");
                    test.assertValueEqual(bed(test).phase(), LocatorTableEntity.Phase.OUTLET, state(test));
                    out.clearContent();
                    out.setChanged();
                }
                if (!restored[1] && bed(test).charge() > 0) {
                    reload(test, BED);
                    restored[1] = true;
                }
                if (!restored[2] && jig(test).charge() > 0) {
                    reload(test, BED.east());
                    restored[2] = true;
                }
                if (t == 460) {
                    test.assertTrue(restored[0] && restored[1] && restored[2], "Three in-flight reloads " + state(test));
                    test.assertValueEqual(out.countItem(TRANSFER_TRAY_ITEM.get()), n * 2, state(test));
                    int perBatch = JigTableEntity.WORK_J + 4 * PickerArmEntity.STROKE_J;
                    test.assertValueEqual(INITIAL - bank(test), n * perBatch, "Exact jig and gripper consumption");
                }
            });
        }
        sequence.thenSucceed();
    }

    private static void fill(GameTestHelper test, AssemblyBed target) {
        for (var ingredient : List.of(IRON_PLATE.get(), IRON_PLATE.get(), Items.COPPER_INGOT,
                Items.COPPER_INGOT, SHAFT_ITEM.get()))
            test.assertTrue(target.receive(test.getLevel(), SOUTH, -1, new ItemStack(ingredient), true) >= 0,
                    "Insert into the real die: " + ingredient);
    }

    /// A blocked conveyor takes the first tray and the slide owes one
    /// more. Re-aim the real hatch, reload and pass on exactly that piece.
    private static void lip(GameTestHelper test) {
        assemble(test, 0);
        var receiver = BED.east(2);
        var position = BED.east();
        var world = test.getLevel();
        var absolute = test.absolutePos(position);
        test.setBlock(receiver, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST));
        test.setBlock(receiver.east(), Blocks.STONE);
        fill(test, bed(test));
        test.startSequence().thenExecuteAfter(90, () -> {
            var jig = jig(test);
            var line = test.getBlockEntity(receiver, TransportBlockEntity.class);
            test.assertTrue(line.cargo().is(TRANSFER_TRAY_ITEM.get()), "First unit on the belt");
            test.assertTrue(jig.phase() == JigTableEntity.Phase.BLOCKED && jig.slide() == 1, "Second waits");
            test.assertTrue(jig.outletBlocked() && jig.getUpdateTag(world.registryAccess()).getBooleanOr("refused", false),
                    "A refused transfer marks the outlet, not the waiting batch");
            test.assertTrue(jig.dispatchedAt() == line.receivedAt(), "The first belt owns the successful handoff");
            var state = jig.getBlockState();
            var ports = MachinePorts.resolve(world, absolute, state);
            for (var side : values()) {
                test.assertTrue(ports.with(MachinePorts.Role.PRODUCT, side).write(world, absolute, state),
                        "Re-aim real outlet");
                var tag = jig.getUpdateTag(world.registryAccess());
                test.assertTrue(!jig.outletBlocked() && !tag.contains("refused") && jig.dispatchedAt() < 0,
                        "A new outlet inherits neither a jam nor a delivery");
                test.assertTrue(tag.getByteOr("outfeed", (byte) -1) == side.ordinal(), "Visible exit " + side);
                test.assertTrue(tag.getIntOr("pending", 0) == 1 && !tag.contains("slide"),
                        "Visible sample count, not stack components");
            }
            test.assertTrue(ports.with(MachinePorts.Role.PRODUCT, NORTH).write(world, absolute, state), "Keep north");
            reload(test, position);
            test.setBlock(position.north(), Blocks.BARREL);
        }).thenExecuteAfter(45, () -> {
            var jig = jig(test);
            var tag = jig.getUpdateTag(world.registryAccess());
            test.assertTrue(tag.getByteOr("outfeed", (byte) -1) == NORTH.ordinal(), "Retained direction");
            test.assertValueEqual(stock(test, position.north()).countItem(TRANSFER_TRAY_ITEM.get()), 1,
                    "Only the pending unit");
            test.assertValueEqual(test.getBlockEntity(receiver, TransportBlockEntity.class).cargo().getCount(),
                    1, "First unit remains at its paid destination");
            test.assertValueEqual(tag.getIntOr("pending", -1), 0, "Clear the loaded shoe");
            test.assertValueEqual(INITIAL - bank(test), JigTableEntity.WORK_J, "No second stroke");
        }).thenSucceed();
    }

    private static void pipeline(GameTestHelper test) {
        assemble(test, 0);
        var bed = bed(test);
        test.assertTrue(bed.receive(test.getLevel(), EAST, -1, new ItemStack(IRON_PLATE.get()), false) < 0,
                "Cannot feed the handoff");
        fill(test, bed);
        fill(test, bed);
        var out = stock(test, BED.east(2));
        long[] stamp = { -1, -1 };
        var sequence = test.startSequence();
        for (int tick = 1; tick <= 100; tick++) {
            sequence.thenExecuteAfter(1, () -> {
                int done = out.countItem(TRANSFER_TRAY_ITEM.get()) / 2;
                if (done > 0 && stamp[done - 1] < 0) stamp[done - 1] = test.getLevel().getGameTime();
            });
        }
        sequence.thenExecute(() -> {
            test.assertValueEqual(out.countItem(TRANSFER_TRAY_ITEM.get()), 4, state(test));
            test.assertValueEqual(stamp[1] - stamp[0], 20L, "One completed set per second after priming");
            test.assertValueEqual(INITIAL - bank(test), 2 * JigTableEntity.WORK_J, "Never charge twice for staging");
            test.assertTrue(bed.isEmpty() && jig(test).isEmpty(), "No retained material");
            // Detach the new stage. The old machine must not retain a
            // hidden speed upgrade, a second die, or a copy of any stock.
            test.setBlock(BED, Blocks.AIR);
            fill(test, jig(test));
            fill(test, jig(test));
            stamp[0] = stamp[1] = -1;
        });
        for (int tick = 1; tick <= 115; tick++) {
            sequence.thenExecuteAfter(1, () -> {
                int done = out.countItem(TRANSFER_TRAY_ITEM.get()) / 2 - 2;
                if (done > 0 && stamp[done - 1] < 0) stamp[done - 1] = test.getLevel().getGameTime();
            });
        }
        sequence.thenExecute(() -> {
            test.assertFalse(jig(test).paired(), "Solo fixture no longer paired");
            test.assertValueEqual(out.countItem(TRANSFER_TRAY_ITEM.get()), 8, stateSingle(test));
            test.assertValueEqual(stamp[1] - stamp[0], 40L, "One solo set every two seconds");
            test.assertValueEqual(INITIAL - bank(test), 4 * JigTableEntity.WORK_J, "Same energy for either route");
        }).thenSucceed();
    }

    private static String stateSingle(GameTestHelper test) {
        return jig(test).phase() + ": " + jig(test).charge() + " J";
    }
}
