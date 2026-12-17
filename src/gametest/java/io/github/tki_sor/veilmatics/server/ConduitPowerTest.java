package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ELECTROLYSIS_CELL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_ACCUMULATOR;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER_OUT;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import java.util.List;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ConduitPowerTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "conduit_power_isolation");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private ConduitPowerTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, ConduitPowerTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static BlockPos port(GameTestHelper test, BlockPos local, Direction face, boolean source) {
        var level = test.getLevel();
        var pos = test.absolutePos(local);
        test.setBlock(local, source
                ? STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE, 7)
                : ELECTROLYSIS_CELL.get().defaultBlockState());
        var state = level.getBlockState(pos);
        var configured = MachinePorts.resolve(level, pos, state).with(source ? POWER_OUT : POWER, face);
        test.assertTrue(configured.write(level, pos, state), "Power face " + face);
        return pos;
    }

    private static LoomPart run(int id, int x, int y, int z, Direction inlet, Direction outlet) {
        int sides = LoomPart.bit(inlet) | LoomPart.bit(outlet);
        return new LoomPart(id, LoomPart.Kind.CABLE, x, y, z, sides, 0, sides, sides, true);
    }

    private static void mount(GameTestHelper test, BlockPos at, LoomPart... lanes) {
        test.assertTrue(Conduits.set(test.getLevel(), test.absolutePos(at), List.of(lanes), false),
                "Conductor layout " + at);
    }

    private static void crossing(GameTestHelper test) {
        var level = test.getLevel();
        var at = new BlockPos(3, 3, 3);
        var cell = test.absolutePos(at);
        var low = run(41, 8, 3, 8, WEST, EAST);
        var high = run(12, 8, 13, 8, NORTH, SOUTH);
        var riser = run(93, 13, 8, 13, DOWN, UP);
        mount(test, at, low, riser, high);
        var a = port(test, at.east(), WEST, false);
        var b = port(test, at.south(), NORTH, false);
        var c = port(test, at.above(), DOWN, false);
        var west = port(test, at.west(), EAST, true);
        test.assertValueEqual(PowerCableBlock.transfer(level, b, null, 1000, 1000, false), 0, "No turn at X/Z");
        test.assertValueEqual(PowerCableBlock.transfer(level, c, null, 1000, 1000, false), 0, "No turn at X/Y");
        var north = port(test, at.north(), SOUTH, true);
        var lower = port(test, at.below(), UP, true);
        test.assertValueEqual(PowerCableBlock.transfer(level, a, null, 4000, 4000, true), 4000, "Full horizontal line");
        test.assertValueEqual(PowerCableBlock.transfer(level, b, null, 2000, 2000, true), 2000, "Second crossing");
        test.assertValueEqual(PowerCableBlock.transfer(level, c, null, 1000, 1000, true), 1000, "Vertical feeder");
        test.assertValueEqual(PowerCircuit.laneW(level, cell, 41), 8000, "Low meter");
        test.assertValueEqual(PowerCircuit.laneW(level, cell, 12), 4000, "High meter");
        test.assertValueEqual(PowerCircuit.laneW(level, cell, 93), 2000, "Riser meter");
        test.assertValueEqual(EnergyBuffer.storedJ(level, west, level.getBlockState(west)), 24000, "West source");
        test.assertValueEqual(EnergyBuffer.storedJ(level, north, level.getBlockState(north)), 26000, "North source");
        test.assertValueEqual(EnergyBuffer.storedJ(level, lower, level.getBlockState(lower)), 27000, "Lower source");
    }

    private static void parallel(GameTestHelper test) {
        var level = test.getLevel();
        var at = new BlockPos(7, 3, 8);
        var cell = test.absolutePos(at);
        var a = run(4, 8, 3, 8, WEST, EAST);
        var b = run(5, 8, 13, 8, WEST, EAST);
        mount(test, at.west(), run(5, 8, 3, 8, WEST, EAST), run(4, 8, 13, 8, NORTH, EAST));
        mount(test, at, b, a);
        mount(test, at.east(), run(11, 8, 13, 8, WEST, SOUTH), run(12, 8, 3, 8, WEST, EAST));
        var west = port(test, at.west(3), EAST, true);
        test.setBlock(at.west(2), POWER_CABLE.get());
        var north = port(test, at.west().north(), SOUTH, true);
        var east = port(test, at.east(2), WEST, false);
        var south = port(test, at.east().south(), NORTH, false);
        var lead = new PowerLead();
        test.assertTrue(lead.trace(level, south, NORTH, Integer.MAX_VALUE) == PowerLead.End.SOURCE
                && lead.point(2).equals(cell) && lead.channel(2) == 5 && lead.point(4).equals(north), "Inspect upper wire");
        var click = PowerCableBlock.inspect(level, cell, 4);
        test.assertTrue(click != null && west.equals(click.sourcePos()), "Select lower wire through legacy cable");
        test.assertValueEqual(PowerCableBlock.transfer(level, east, null, 4000, 4000, false), 4000, "Dry run");
        test.assertValueEqual(PowerCircuit.laneW(level, cell, 4), 0, "No charge on probe");
        var reverse = new LoomPart(4, a.kind(), 8, 3, 8, a.sides(), 0, LoomPart.bit(EAST), LoomPart.bit(WEST), true);
        mount(test, at, reverse, b);
        test.assertValueEqual(PowerCableBlock.transfer(level, east, null, 4000, 4000, false), 0, "One-way does not reroute");
        mount(test, at, a, b);
        test.assertValueEqual(PowerCableBlock.transfer(level, east, null, 4000, 4000, true), 4000, "Lower payment");
        test.assertValueEqual(PowerCableBlock.transfer(level, south, null, 1000, 2000, true), 1000, "Upper payment");
        mount(test, at, b);
        test.assertTrue(lead.trace(level, east, WEST, Integer.MAX_VALUE) == PowerLead.End.CABLE, "Removed lead ends at elbow");
        test.assertValueEqual(PowerCableBlock.transfer(level, east, null, 1, 1, false), 0, "Removed line");
        test.assertValueEqual(PowerCableBlock.transfer(level, south, null, 1000, 2000, true), 1000, "Sibling kept");
        test.assertValueEqual(PowerCircuit.laneW(level, cell, 5), 4000, "Sibling meter kept");
        test.assertValueEqual(EnergyBuffer.storedJ(level, north, level.getBlockState(north)), 26000, "No crossfeed");
        var lane = b;
        int inlet = LoomPart.bit(WEST);
        var blocked = new LoomPart(lane.id(), lane.kind(), lane.x(), lane.y(), lane.z(),
                lane.sides(), inlet, lane.input(), lane.output(), lane.fixed());
        mount(test, at, blocked);
        test.assertTrue(lead.trace(level, south, NORTH, Integer.MAX_VALUE) == PowerLead.End.PORT_CLOSED,
                "Report the closed port on the surviving circuit");
        var reversed = new LoomPart(lane.id(), lane.kind(), lane.x(), lane.y(), lane.z(),
                lane.sides(), 0, lane.input() & ~inlet, lane.output(), lane.fixed());
        mount(test, at, reversed);
        test.assertTrue(lead.trace(level, south, NORTH, Integer.MAX_VALUE) == PowerLead.End.PORT_REVERSED,
                "Distinguish a reversed cable port from a switch");
        test.assertValueEqual(PowerCableBlock.transfer(level, south, null, 1, 1, false), 0,
                "The probe must not permit reverse transfer");
        mount(test, at, lane);
        var machine = level.getBlockState(north);
        test.assertTrue(MachinePorts.resolve(level, north, machine).with(POWER_OUT, NORTH).write(level, north, machine),
                "Turn source away");
        test.assertTrue(lead.trace(level, south, NORTH, Integer.MAX_VALUE) == PowerLead.End.CABLE,
                "Do not trace across the back of a generator");
        test.assertValueEqual(PowerCableBlock.transfer(level, south, null, 1, 1, false), 0, "No outlet");
    }

    private static void sameFace(GameTestHelper test) {
        var level = test.getLevel();
        var at = new BlockPos(8, 3, 3);
        var cell = test.absolutePos(at);
        var supply = run(21, 8, 3, 8, WEST, EAST);
        var outlet = run(2, 8, 13, 8, EAST, NORTH);
        mount(test, at, outlet, supply);
        var west = port(test, at.west(), EAST, true);
        var load = port(test, at.north(), SOUTH, false);
        test.setBlock(at.east(), POWER_ACCUMULATOR.get());
        var cabinet = test.absolutePos(at.east());
        var state = level.getBlockState(cabinet);
        var wiring = MachinePorts.resolve(level, cabinet, state).with(POWER, WEST).with(POWER_OUT, WEST);
        test.assertTrue(wiring.write(level, cabinet, state), "Both sockets face west");
        test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, false), 0,
                "An empty accumulator cannot bypass its own output");
        POWER_ACCUMULATOR.get().tick(state, level, cabinet, level.getRandom());
        test.assertValueEqual(EnergyBuffer.storedJ(level, cabinet, level.getBlockState(cabinet)), 2000,
                "The low contact charges the cabinet");
        test.assertValueEqual(PowerCableBlock.transfer(level, load, null, 1000, 1000, true), 1000,
                "The top contact discharges the cabinet");
        test.assertValueEqual(EnergyBuffer.storedJ(level, west, level.getBlockState(west)), 26000,
                "The generator pays only for charging");
        test.assertValueEqual(EnergyBuffer.storedJ(level, cabinet, level.getBlockState(cabinet)), 1000,
                "Stored charge debited exactly once");
        test.assertValueEqual(PowerCircuit.laneW(level, cell, 21), 4000, "Charge lane measured in isolation");
        test.assertValueEqual(PowerCircuit.laneW(level, cell, 2), 2000, "Supply lane measured in isolation");
        mount(test, at, supply);
        test.assertValueEqual(LoomLinks.terminal(Conduits.at(level, cell), EAST, true, false), -1,
                "Removing the outlet must not redirect it to the charge lead");

        // Equal-height conductors use stable ids to break a physical tie.
        // Removing the input used to turn the remaining output into a charger.
        var rear = run(41, 8, 8, 13, WEST, EAST);
        var front = run(52, 8, 8, 3, EAST, NORTH);
        mount(test, at, rear, front);
        mount(test, at, front);
        var survivor = Conduits.at(level, cell);
        test.assertValueEqual(LoomLinks.terminal(survivor, EAST, true, false), 52,
                "A side-by-side output stays seated when its input is removed");
        test.assertValueEqual(LoomLinks.terminal(survivor, EAST, true, true), -1,
                "The vacated inlet cannot borrow the survivor");
        var kept = survivor.getFirst();
        test.assertTrue(kept.accepts(NORTH) && kept.sends(NORTH) && !kept.sends(EAST)
                && kept.accepts(EAST), "Only the actual socket end becomes directional");
        mount(test, at, rear, front);
        mount(test, at, rear.withSides(LoomPart.bit(WEST)), front);
        var closed = Conduits.at(level, cell);
        test.assertValueEqual(LoomLinks.terminal(closed, EAST, true, false), 52,
                "Closing only the inlet arm also preserves the outlet");

        var highRear = rear.move(8, 13, 13);
        var highFront = front.move(8, 13, 3);
        mount(test, at, highRear, highFront);
        mount(test, at, highRear);
        test.assertValueEqual(LoomLinks.terminal(Conduits.at(level, cell), EAST, true, true), 41,
                "A high input does not become the output");
        test.assertTrue(wiring.with(POWER_OUT, EAST).write(level, cabinet, state), "Disconnect the shared face");
        mount(test, at, rear, front);
        mount(test, at, front);
        test.assertValueEqual(Conduits.at(level, cell).getFirst(), front,
                "A conventional single-port neighbour cannot retune a passing cable");
    }

    private static void check(GameTestHelper test) {
        crossing(test);
        parallel(test);
        sameFace(test);
        test.succeed();
    }
}
