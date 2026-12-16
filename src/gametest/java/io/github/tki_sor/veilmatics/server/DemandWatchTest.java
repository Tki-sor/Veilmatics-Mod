package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class DemandWatchTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "demand_watch");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(5, 3, 3);
    private DemandWatchTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, DemandWatchTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    /// Exercise real dispatch and the directional contact, not a scripted
    /// change to the dial's display state. Tick 0 can fall anywhere within
    /// a power window; four real transfers always cover three full windows.
    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var motor = SITE.north();
        var bank = SITE.south();
        var gauge = SITE.above();
        var source = test.absolutePos(bank);
        var end = test.absolutePos(motor);
        test.setBlock(motor, ELECTRIC_MOTOR.get().defaultBlockState()
                .setValue(ElectricMotorBlock.FACING, Direction.NORTH));
        test.setBlock(SITE, POWER_CABLE.get());
        test.setBlock(bank, POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(PowerAccumulatorBlock.CHARGE, 3));
        test.assertTrue(EnergyBuffer.storeJ(level, source, level.getBlockState(source), 3*Electrical.MOTOR_J), "Store 12 kJ");
        test.setBlock(gauge, DEMAND_WATCH.get().defaultBlockState().setValue(DemandWatchBlock.OUTPUT, Direction.EAST));
        test.setBlock(gauge.east(), SHAFT_FORK.get());
        test.setBlock(gauge.west(), SHAFT_FORK.get());
        var unit = (DemandDial) level.getBlockEntity(test.absolutePos(gauge));
        var face = unit.watch();
        for (int i=0; i<4; ++i) test.runAfterDelay(6+10*i, () ->
            test.assertValueEqual(PowerCableBlock.transfer(level, end, Direction.SOUTH, 3000, 3000, true), 3000, "Draw 3 kJ"));
        test.runAfterDelay(37, () -> {
            test.assertValueEqual(face.watts(), 6000, "6 kW on the cable");
            test.assertValueEqual(face.comparator(), 12, "Dial output");
            var tape = unit.print(level);
            test.assertTrue(tape != null && tape.valid() && tape.replay().shed(), "Real demand punches");
            test.assertTrue(!tape.turn().replay().shed(), "A higher pin clears the startup on paper");
            var paper = DemandSlipItem.copy(tape);
            test.assertTrue(tape.equals(DemandSlipItem.read(paper.copy())), "Stack copy keeps actual demand");
            var bytes = io.netty.buffer.Unpooled.buffer();
            try {
                DemandSlipItem.STREAM.encode(bytes, tape);
                test.assertTrue(tape.equals(DemandSlipItem.STREAM.decode(bytes)), "Load trace stream");
            } finally {
                bytes.release();
            }
            var encoded = DemandSlipItem.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, tape).getOrThrow();
            test.assertTrue(tape.equals(DemandSlipItem.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, encoded)
                    .getOrThrow()), "Load trace save");
            test.assertBlockProperty(gauge.east(), ShaftForkBlock.POWERED, true);
            test.assertBlockProperty(gauge.west(), ShaftForkBlock.POWERED, false);
        });
        test.runAfterDelay(68, () -> {
            test.assertValueEqual(face.watts(), 0, "Settled");
            test.assertValueEqual(face.peak(), 6000, "Witness");
            test.assertBlockProperty(gauge.east(), ShaftForkBlock.POWERED, true);
        });
        test.runAfterDelay(121, () -> {
            test.assertBlockProperty(gauge.east(), ShaftForkBlock.POWERED, false);
            test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 0, "No free delivery");
            test.assertValueEqual(face.peak(), 6000, "Peak retained across auto reset");
            unit.setNotch(level, 3);
            test.assertTrue(unit.print(level) != null, "Writing the same pin leaves the chart intact");
            unit.setNotch(level, 4);
            test.assertTrue(unit.print(level) == null && face.threshold() == 8000 && face.peak() == 6000,
                    "A new pin starts its own trace without importing power");
            test.succeed();
        });
    }
}
