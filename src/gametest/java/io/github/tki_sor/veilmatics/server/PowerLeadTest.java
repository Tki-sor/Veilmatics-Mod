package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ELECTROLYSIS_CELL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.FEEDER_GOVERNOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.HEAD_RUNNER;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.INDUSTRIAL_ANALYZER;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_ACCUMULATOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SPAN_MAST;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SUNWELL;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_DISCONNECT;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.WIRE_BRIDGE;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerLead.End;
import java.util.Set;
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
public final class PowerLeadTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "power_meter_continuity");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(11, 3, 3);
    private PowerLeadTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, PowerLeadTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    /// A continuity trace is allowed to see the mounted gate, but must neither
    /// spend stored energy nor use an unverified direction at an idle junction.
    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var load = test.absolutePos(SITE);
        var source = load.west(4);
        int ceiling = load.getY();
        test.setBlock(SITE, ELECTROLYSIS_CELL.get());
        var state = level.getBlockState(load);
        var machine = MachinePorts.resolve(level, load, state).with(POWER, Direction.WEST);
        test.assertTrue(machine.write(level, load, state), "Socket faces west");
        var lead = new PowerLead();
        test.assertValueEqual(lead.trace(level, load, Direction.WEST, ceiling), End.SOCKET, "No contact");
        var gate = POWER_DISCONNECT.get().defaultBlockState().setValue(PowerDisconnectBlock.AXIS, Direction.Axis.X);
        test.setBlock(SITE.west(2), gate);
        test.setBlock(SITE.west(4), STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.CHARGE, 5).setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        for (int i : new int[] {1, 3}) {
            test.setBlock(SITE.west(i), PowerCableBlock.connections(level, load.west(i),
                    POWER_CABLE.get().defaultBlockState(), Set.of()));
        }
        test.assertValueEqual(lead.trace(level, load, Direction.WEST, ceiling), End.SOURCE, "Closed gate");
        test.assertValueEqual(lead.size(), 5, "Both terminals and three spans");
        test.assertValueEqual(lead.point(4), source, "Ends at the boiler");
        var tap = load.west();
        var store = SITE.west(3).south();
        var battery = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.CHARGE, 5);
        test.setBlock(store, battery.setValue(PowerAccumulatorBlock.FACING, Direction.SOUTH));
        var rear = SupplyAudit.measure(level, tap, level.getBlockState(tap));
        test.assertValueEqual(rear.capacityW(), 8000, "Installed rating of the boiler");
        test.assertValueEqual(rear.reserveJ(), -1, "Do not meter the charging port as an outlet");
        test.setBlock(store, battery.setValue(PowerAccumulatorBlock.FACING, Direction.NORTH));
        var face = SupplyAudit.measure(level, tap, level.getBlockState(tap));
        test.assertValueEqual(face.reserveJ(), 20_000, "Read stored energy without spending it");
        test.assertValueEqual(face.capacityW(), 8000, "Reserve does not count as generation");
        test.assertValueEqual(face.signal(), SupplyAudit.Signal.NONE, "Stored power needs no fresh fuel");
        test.assertValueEqual(face.generatedW() + face.supportW() + face.throughW(), 0, "No test load");
        test.setBlock(store, Blocks.AIR);
        test.assertValueEqual(lead.trace(level, load, Direction.WEST, ceiling-1), End.UNKNOWN, "Cut above the camera");
        test.setBlock(SITE.west(2), gate.setValue(PowerDisconnectBlock.OPEN, true));
        test.assertValueEqual(lead.trace(level, load, Direction.WEST, ceiling), End.OPEN, "Open knife");
        var open = SupplyAudit.measure(level, tap, level.getBlockState(tap));
        test.assertValueEqual(open.capacityW(), 0, "A disconnected generator never contributes to supply");
        test.assertValueEqual(open.signal(), SupplyAudit.Signal.SWITCH, "A fault beyond an open knife is invisible");
        test.assertValueEqual(lead.point(lead.size()-1), load.west(2), "Halt before searching past a break");
        var diode = POWER_DISCONNECT.get().getStateDefinition().getPossibleStates().stream()
                .filter(s -> PowerDisconnectBlock.port(s, Direction.WEST) && !s.getValue(PowerDisconnectBlock.OPEN)
                        && !s.getValue(PowerDisconnectBlock.AUTOMATIC) && !PowerDisconnectBlock.allowsSearch(s, Direction.WEST))
                .findFirst().orElseThrow();
        test.setBlock(SITE.west(2), diode);
        test.assertValueEqual(lead.trace(level, load, Direction.WEST, ceiling), End.REVERSED, "Reversed gate");
        test.setBlock(SITE.west().south(), POWER_CABLE.get());
        test.assertValueEqual(lead.trace(level, load, Direction.WEST, ceiling), End.FORK, "Do not guess at a tee");
        test.setBlock(SITE.west().south(), Blocks.AIR);
        test.setBlock(SITE.west(2), Blocks.AIR);
        test.assertValueEqual(lead.trace(level, load, Direction.WEST, ceiling), End.CABLE, "Broken lead");
        test.assertValueEqual(lead.size(), 2, "Only confirmed wiring");
        test.setBlock(SITE, INDUSTRIAL_ANALYZER.get());
        test.setBlock(SITE.west(2), gate.setValue(PowerDisconnectBlock.OPEN, true));
        test.assertValueEqual(lead.traceAny(level, load, ceiling+1), End.OPEN, "Find a single feed without a fixed face");
        test.assertValueEqual(lead.point(2), load.west(2), "Stop at the actual switch");
        test.setBlock(SITE.above(), POWER_CABLE.get());
        test.assertValueEqual(lead.traceAny(level, load, ceiling+1), End.FORK, "Do not guess between two candidate feeds");
        test.assertValueEqual(lead.size(), 1, "No arbitrary preferred face");
        test.assertValueEqual(lead.traceAny(level, load, ceiling), End.UNKNOWN, "Second lead behind cutaway");
        test.setBlock(SITE.west(), Blocks.AIR);
        test.assertValueEqual(lead.traceAny(level, load, ceiling+1), End.CABLE, "Find remaining vertical feed");
        test.assertValueEqual(lead.point(1), load.above(), "Vertical socket");
        test.setBlock(SITE.above(), WIRE_BRIDGE.get().defaultBlockState().setValue(WireBridgeBlock.AXIS, Direction.Axis.X));
        test.assertValueEqual(lead.traceAny(level, load, ceiling+2), End.CABLE, "Dead lower lane");
        test.assertTrue(lead.lowerLane(1), "Do not confuse an adjacent live crossing with this rising wire");
        test.setBlock(SITE.above(), Blocks.AIR);
        test.assertValueEqual(lead.traceAny(level, load, ceiling+1), End.SOCKET, "No wiring left");
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 20_000, "Zero cost");
        test.assertValueEqual(PowerCircuit.actualW(level, load), 0, "Not a paid edge");
        var local = source.east();
        test.setBlock(SITE.west(4), level.getBlockState(source).setValue(SteamGeneratorBlock.CHARGE, 0));
        test.assertValueEqual(SupplyAudit.measure(level, local, level.getBlockState(local)).signal(),
                SupplyAudit.Signal.STEAM_WATER, "No load is recorded when a dry boiler refuses a bid");
        test.setBlock(SITE.west(4).above(), Blocks.BARREL);
        var full = Blocks.WATER_CAULDRON.defaultBlockState().setValue(
                net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3);
        test.setBlock(SITE.west(5), full);
        test.assertValueEqual(SupplyAudit.measure(level, local, level.getBlockState(local)).signal(),
                SupplyAudit.Signal.STEAM_FUEL, "A full cauldron changes the next required supply");
        test.assertTrue(level.getBlockState(source.west()) == full, "Reading a dry fuel box never drains the vessel");
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 0, "Metering cannot fire the boiler");
        test.setBlock(SITE.west(4).south(), Blocks.REDSTONE_BLOCK);
        test.assertValueEqual(SupplyAudit.measure(level, local, level.getBlockState(local)).signal(),
                SupplyAudit.Signal.LOCKED, "Redstone stops the machine before any fuel check");
        test.setBlock(SITE.west(4).south(), Blocks.AIR);

        test.setBlock(SITE.west(4), level.getBlockState(source).setValue(SteamGeneratorBlock.CHARGE, 5));
        test.setBlock(SITE.west(2), FEEDER_GOVERNOR.get().defaultBlockState()
                .setValue(FeederGovernorBlock.AXIS, Direction.Axis.X).setValue(FeederGovernorBlock.LIMIT, 1));
        test.setBlock(SITE.west(), POWER_CABLE.get());
        test.assertValueEqual(PowerCableBlock.transfer(level, load, Direction.WEST, 2000, 2000, true),
                500, "One kW feeder on a four kW bid");
        var limited = SupplyAudit.measure(level, tap, level.getBlockState(tap));
        test.assertValueEqual(limited.signal(), SupplyAudit.Signal.LIMITER, "Check a saturated governor before the boiler");
        test.assertValueEqual(limited.missingW(), 3000, "Report the unpaid part only on the load side");
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 19_500,
                "Metering cannot consume the partial release");
        spanMeter(test);

        // Keep this tap independent of both old circuits. No diagnostic action
        // is allowed to start the receiver or force a water transfer.
        var at = SITE.north(2);
        var wire = test.absolutePos(at);
        test.setBlock(at.west(), SUNWELL.get().defaultBlockState().setValue(SunwellBlock.FACING, Direction.EAST));
        test.setBlock(at, POWER_CABLE.get());
        test.assertValueEqual(SupplyAudit.measure(level, wire, level.getBlockState(wire)).signal(),
                SupplyAudit.Signal.SOLAR_FOCUS, "A bare solar receiver is not spare generation");
        test.setBlock(at.west(), HEAD_RUNNER.get().defaultBlockState().setValue(HeadRunnerBlock.FACING, Direction.EAST));
        test.startSequence().thenExecuteAfter(13, () -> {
            var reading = SupplyAudit.measure(level, wire, level.getBlockState(wire));
            test.assertValueEqual(reading.signal(), SupplyAudit.Signal.HEAD_INTAKE, "Runner needs a water column");
            test.assertValueEqual(reading.loadW(), 0, "Probe does not bid for power");
        }).thenSucceed();
    }

    private static void spanMeter(GameTestHelper test) {
        var level = test.getLevel();
        var site = SITE.south(4);
        var tap = test.absolutePos(site);
        var wire = POWER_CABLE.get().defaultBlockState();
        var head = SPAN_MAST.get().defaultBlockState().setValue(SpanMastBlock.DOWN, false);
        var receive = head.setValue(SpanMastBlock.FACING, Direction.EAST).setValue(SpanMastBlock.RECEIVE, true);
        var feed = head.setValue(SpanMastBlock.FACING, Direction.WEST).setValue(SpanMastBlock.RECEIVE, false);
        var boiler = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST);
        test.setBlock(site.west(), receive);
        test.setBlock(site.west(5), feed);
        test.setBlock(site.west(6), wire);
        test.setBlock(site.west(7), boiler);
        test.setBlock(site, wire);
        var blocked = SupplyAudit.measure(level, tap, wire);
        test.assertTrue(blocked.remote(), "The dry boiler is across the span");
        test.assertValueEqual(blocked.signal(), SupplyAudit.Signal.STEAM_WATER, "Read the feeder with no simulated bid");
        test.assertValueEqual(blocked.capacityW(), 0, "Never book distant production as local nameplate");
        test.setBlock(site.west(7), boiler.setValue(SteamGeneratorBlock.CHARGE, 3));
        test.assertValueEqual(SupplyAudit.measure(level, tap, wire).signal(), SupplyAudit.Signal.NONE, "The far source is now ready");
        test.assertValueEqual(EnergyBuffer.storedJ(level, tap.west(7), level.getBlockState(tap.west(7))), 12_000,
                "The wire carries no test power");
        test.setBlock(site.west(3), Blocks.STONE);
        var span = SupplyAudit.measure(level, tap, wire);
        test.assertValueEqual(span.signal(), SupplyAudit.Signal.SPAN_BLOCKED, "Diagnose a physical obstruction first");
        test.assertTrue(!span.remote(), "Obstructed conductor is not a distant boiler fault");
        test.setBlock(site.west(3), Blocks.AIR);
        test.setBlock(site.west(6), Blocks.AIR);
        test.assertValueEqual(SupplyAudit.measure(level, tap, wire).signal(), SupplyAudit.Signal.SPAN_INPUT,
                "Find the missing wire behind a valid mast");

        // A working span carries a boiler's output, not another accumulator's charge.
        var bank = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, Direction.EAST);
        var load = tap.east();
        var source = tap.west(7);
        test.setBlock(site.east(), bank);
        test.setBlock(site.west(6), wire);
        test.setBlock(site.west(7), bank.setValue(PowerAccumulatorBlock.CHARGE, 6));
        test.assertValueEqual(PowerCableBlock.transfer(level, load, Direction.WEST, 1000, 2000, false),
                0, "Do not quote another accumulator through an overhead span");
        test.assertValueEqual(PowerCableBlock.transfer(level, load, Direction.WEST, 1000, 2000, true),
                0, "Never drain one store to fill another through the mast");
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 24_000,
                "The remote bank retains its energy");
        test.setBlock(site.west(7), boiler.setValue(SteamGeneratorBlock.CHARGE, 3));
        test.assertValueEqual(PowerCableBlock.transfer(level, load, Direction.WEST, 1000, 2000, false),
                1000, "A remote boiler can charge the local accumulator");
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 12_000,
                "Quoting a remote source is free");
        test.assertValueEqual(PowerCableBlock.transfer(level, load, Direction.WEST, 1000, 2000, true),
                1000, "A live charging path delivers the quoted joules");
        int paid = io.github.tki_sor.veilmatics.simulation.SpanLoss.request(1000, 4, 0, false);
        test.assertValueEqual(EnergyBuffer.storedJ(level, source, level.getBlockState(source)), 12_000 - paid,
                "The boiler pays the cable loss once");
    }
}
