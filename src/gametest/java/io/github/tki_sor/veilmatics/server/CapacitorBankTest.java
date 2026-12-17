package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CAPACITOR_BANK;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.DEMAND_WATCH;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_ACCUMULATOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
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
public final class CapacitorBankTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "capacitor_bank");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(6, 3, 4);
    private CapacitorBankTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, CapacitorBankTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 300, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }


    /// Two charge taps on a folded bank must share the same paid energy.
    /// Exercise an actual generator and cable, not a direct write to the bus.
    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var root = test.absolutePos(SITE);
        var second = root.south(3);
        var source = root.west(2);
        var first = root.south();
        var end = first.south().above();

        var box = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, Direction.EAST);
        test.setBlock(SITE, box.setValue(PowerAccumulatorBlock.CHARGE, 8));
        test.setBlock(SITE.south(), CAPACITOR_BANK.get());
        test.setBlock(SITE.south().above(), CAPACITOR_BANK.get());
        test.setBlock(SITE.south(2).above(), CAPACITOR_BANK.get());
        test.setBlock(SITE.south(2), CAPACITOR_BANK.get());
        test.setBlock(SITE.west(), POWER_CABLE.get());
        test.setBlock(SITE.above(), DEMAND_WATCH.get().defaultBlockState()
                .setValue(DemandWatchBlock.OUTPUT, Direction.EAST));
        test.setBlock(SITE.west(2), STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        test.assertValueEqual(CapacitorBus.inspect(level, root).size(), 4, "Each folded card appears once");
        test.assertValueEqual(CapacitorBus.inspect(level, root).capacityJ(), 128_000, "Four independent cabinets");
        test.assertTrue(level.getBlockState(first).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.UP),
                "The riser has a live terminal");
        test.assertTrue(CapacitorBus.inspect(level, end).hosted(), "The far end reaches the charging head");

        test.runAfterDelay(170, () -> {
            var full = CapacitorBus.inspect(level, root);
            var tap = (DemandDial) level.getBlockEntity(root.above());
            test.assertTrue(tap != null && tap.watch().reserve() && tap.watch().shed(),
                    "The actual charge on the whole folded bank is below the red line");
            test.assertValueEqual(tap.watch().reading(), 3000, "60 of 160 kJ fills 37.5% of the dial");
            var record = tap.print(level);
            test.assertTrue(record != null && record.goalJ() == 160_000 && record.loads().getLast() == 60_000,
                    "The storage trace reports joules, not an invented 3 kW load");
            var savedTape = DemandSlipItem.read(DemandSlipItem.copy(record));
            test.assertTrue(record.equals(savedTape) && savedTape.replay().shed(),
                    "The pulled strip preserves the live low-reserve signal");
            var bytes = io.netty.buffer.Unpooled.buffer();
            try {
                DemandSlipItem.STREAM.encode(bytes, record);
                test.assertValueEqual(DemandSlipItem.STREAM.decode(bytes), record, "Storage trace wire round-trip");
                test.assertTrue(!bytes.isReadable(), "No trailing words");
            } finally {
                bytes.release();
            }
            test.assertTrue(level.hasNeighborSignal(root.above().east()) && !level.hasNeighborSignal(root),
                    "The reserve relay disconnects a lateral branch, never the monitored charging head");
            int left = EnergyBuffer.storedJ(level, source, level.getBlockState(source));
            int here = EnergyBuffer.storedJ(level, root, level.getBlockState(root));
            test.assertValueEqual(left + here + full.chargeJ(), 60_000, "No energy created during charging");
            test.assertValueEqual(full.chargeJ(), 28_000, "The live supply fills storage behind a full box");
            test.assertValueEqual(here, 32_000, "A partial last step stays in the original clock");
            test.assertValueEqual(new PowerModules().shell(level.getBlockState(first)).getValue(CapacitorBankBlock.CHARGE),
                    0, "Copying an enclosure cannot duplicate charge");

            test.setBlock(SITE.south(3), box);
            test.setBlock(SITE.south(3).east(), Blocks.REDSTONE_BLOCK);
            test.runAfterDelay(20, () -> {
                test.assertValueEqual(EnergyBuffer.storedJ(level, second, level.getBlockState(second)),
                        0, "An inhibited second head stays cold");
                test.setBlock(SITE.south(3).east(), Blocks.AIR);
                test.runAfterDelay(16, () -> {
                    var r = level.getBlockState(second);
                    int own = EnergyBuffer.storedJ(level, second, r);
                    test.assertTrue(own > 0, "A remote head can start from the shared charged bank");
                    var seen = new LongOpenHashSet();
                    int saved = CapacitorBus.inspect(level, root).uniqueJ(level, seen);
                    test.assertValueEqual(CapacitorBus.inspect(level, second).uniqueJ(level, seen), 0,
                            "A two-headed meter must count a cabinet only once");
                    test.assertValueEqual(here + own + saved, 60_000, "Cold start consumes real card energy");
                    test.assertValueEqual(PowerAccumulatorBlock.release(level, second, r, Direction.EAST, 731, false),
                            731, "The fractional draw can be quoted");
                    test.assertValueEqual(EnergyBuffer.storedJ(level, second, r), own, "Quoting did not spend charge");
                    test.assertValueEqual(PowerAccumulatorBlock.release(level, second, r, Direction.EAST, 731, true),
                            731, "The fractional draw was paid");
                    int remaining = EnergyBuffer.storedJ(level, second, level.getBlockState(second));
                    test.assertValueEqual(here + remaining + CapacitorBus.inspect(level, second).chargeJ(),
                            59_269, "Taking a card leaves the exact fractional tail in the head");
                    test.setBlock(SITE.south(2), Blocks.AIR);
                    test.assertValueEqual(CapacitorBus.inspect(level, second).size(), 0, "An open conductor cannot borrow");
                    test.assertTrue(!level.getBlockState(first).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SOUTH),
                            "A broken joint closes the old terminal");
                    test.succeed();
                });
            });
        });
    }
}
