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

    private static LoomPart wire(int id, int height, int offset, Direction from, Direction to) {
        int ends = LoomPart.bit(from) | LoomPart.bit(to);
        return new LoomPart(id,LoomPart.Kind.SIGNAL,8,height,offset,ends,0,ends,ends,true);
    }

    private static void restock(GameTestHelper test) {
        var level = test.getLevel();
        var at = new BlockPos(6,11,6);
        var stock = at.east();
        var sensor = stock.south();
        var ctl = io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STOCK_SENSOR.get();
        var unit = io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.METERED_FEEDER.get();
        test.setBlock(stock,net.minecraft.world.level.block.Blocks.BARREL);
        test.setBlock(at.west(),net.minecraft.world.level.block.Blocks.BARREL);
        var dest = (net.minecraft.world.Container) level.getBlockEntity(test.absolutePos(stock));
        var supply = (net.minecraft.world.Container) level.getBlockEntity(test.absolutePos(at.west()));
        var iron = net.minecraft.world.item.Items.RAW_IRON;
        dest.setItem(0,new net.minecraft.world.item.ItemStack(iron,15));
        supply.setItem(0,new net.minecraft.world.item.ItemStack(iron,5));
        test.setBlock(sensor,ctl.defaultBlockState().setValue(StockSensorBlock.FACING,NORTH));
        test.setBlock(at,unit.defaultBlockState().setValue(MeteredFeederBlock.FACING,EAST));
        var bend = at.south(2);
        test.setBlock(bend,io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT.get()
                .defaultBlockState().setValue(TransportBlock.FACING,WEST));
        mount(test,sensor.south(),wire(1,3,8,NORTH,WEST));
        mount(test,bend,wire(1,3,8,EAST,NORTH));
        mount(test,at.south(),wire(1,3,8,SOUTH,NORTH));
        test.assertTrue(level.getBlockState(test.absolutePos(bend)).getValue(TransportBlock.UNDER),
                "Live control conductor runs below a physical conveyor");
        var probe=test.absolutePos(sensor);
        var feeder=test.absolutePos(at);
        SignalLanes.settle(level);
        // Both machines may receive their scheduled tick before the signal network's end-of-tick pass.
        Runnable sample=() -> ctl.tick(level.getBlockState(probe),level,probe,level.getRandom());
        Runnable dispatch=() -> unit.tick(level.getBlockState(feeder),level,feeder,level.getRandom());
        sample.run(); dispatch.run();
        test.assertValueEqual(dest.getItem(0).getCount(),16,"Delivery tops up warehouse stock to set point");
        sample.run(); dispatch.run();
        test.assertTrue(!level.hasNeighborSignal(feeder) && SignalLanes.held(level,feeder),
                "Remote stock sensor holds feeder without leaking redstone from the belt");
        test.assertValueEqual(SignalLanes.origin(level,test.absolutePos(bend),1),probe,
                "Meter under the belt identifies the stock sensor that stopped delivery");
        test.assertValueEqual(supply.getItem(0).getCount(),4,"Full warehouse stops real material delivery");
        dest.removeItem(0,1);
        sample.run(); dispatch.run();
        test.assertValueEqual(dest.getItem(0).getCount(),16,"Taking one reopens supply");
        test.assertValueEqual(supply.getItem(0).getCount(),3,"Exactly one replacement leaves supply");
    }

    private static void controls(GameTestHelper test) {
        var level = test.getLevel();
        var rack = new BlockPos(7, 8, 7);
        var left = rack.west();
        var right = rack.east();
        var source = left.west();
        var spareSource = left.north();
        var first = test.absolutePos(right.east());
        var second = test.absolutePos(right.south());
        var gate = io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_DISCONNECT.get()
                .defaultBlockState().setValue(PowerDisconnectBlock.AUTOMATIC,true);
        test.setBlock(right.east(),gate);
        test.setBlock(right.south(),gate);
        var w1 = wire(7,3,3,WEST,EAST);
        var w2 = wire(6,13,13,WEST,EAST);
        int upright = LoomPart.bit(UP) | LoomPart.bit(DOWN);
        var cable = run(4,3,8,8,UP,DOWN);
        var water = new LoomPart(9,LoomPart.Kind.WATER,13,8,8,upright,0,upright,upright,true);
        mount(test,left,w1.withId(6),wire(7,13,13,NORTH,EAST));
        mount(test,rack,w2,water,cable,w1);
        mount(test,right,w1.withId(6),wire(7,13,13,WEST,SOUTH));
        test.setBlock(source,net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK);
        SignalLanes.settle(level);
        test.assertTrue(!PowerDisconnectBlock.closed(level,first,level.getBlockState(first))
                && PowerDisconnectBlock.closed(level,second,level.getBlockState(second)),
                "First signal opens only its knife switch; isolated lines do not share the carrier");
        test.assertValueEqual(SignalLanes.origin(level,test.absolutePos(rack),w1.id()),test.absolutePos(source),
                "Meter follows the actual powered strand across the rack");
        test.assertTrue(SignalLanes.origin(level,test.absolutePos(rack),w2.id()) == null,
                "Dark parallel strand does not borrow the other source");
        test.assertTrue(!level.hasNeighborSignal(first) && !level.hasNeighborSignal(second),
                "Carrier never emits vanilla redstone into the adjacent room");
        test.assertTrue(level.getBlockState(first).getValue(PowerDisconnectBlock.OPEN)
                && !level.getBlockState(second).getValue(PowerDisconnectBlock.OPEN),
                "Actual switch animation follows the selected wire");
        var cell = Conduits.get(level,test.absolutePos(rack));
        test.assertValueEqual(cell.signal(cell.parts().indexOf(w1)),14,"Signal drops one per cell");
        test.setBlock(spareSource,net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK);
        SignalLanes.settle(level);
        test.assertTrue(!PowerDisconnectBlock.closed(level,second,level.getBlockState(second)),
                "Second switch responds to its own source");
        var muted = new LoomPart(w1.id(),w1.kind(),w1.x(),w1.y(),w1.z(),w1.sides(),
                LoomPart.bit(EAST),w1.input(),w1.output(),true);
        mount(test,rack,w2,water,cable,muted);
        SignalLanes.settle(level);
        test.assertTrue(PowerDisconnectBlock.closed(level,first,level.getBlockState(first))
                && !PowerDisconnectBlock.closed(level,second,level.getBlockState(second)),
                "Closing one output only restores its own circuit");
        mount(test,rack,w2,water,cable,w1);
        test.setBlock(spareSource,net.minecraft.world.level.block.Blocks.AIR);
        SignalLanes.settle(level);
        test.assertTrue(!PowerDisconnectBlock.closed(level,first,level.getBlockState(first))
                && PowerDisconnectBlock.closed(level,second,level.getBlockState(second)),
                "Reconnected wire relays its source; removing the other source discharges the other line");
        var drawing = new LoomDrawing(List.of(w1,w2),List.of(0L,0L));
        test.assertValueEqual(LoomDrawing.read(drawing.note(ModuleRule.Note.EMPTY)),drawing,"Signal survives blueprint round-trip");
    }

    private static void copyRelay(GameTestHelper t, BlockPos original) {
        var level = t.getLevel();
        var src = t.absolutePos(original);
        var pin = t.absolutePos(new BlockPos(6,6,7));
        var worker = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"lineman"));
        worker.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(pin.west()));
        WorkshopReach.update(worker.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE),true);
        var powered = net.minecraft.world.level.block.RepeaterBlock.POWERED;
        var facing = net.minecraft.world.level.block.RepeaterBlock.FACING;
        var delay = net.minecraft.world.level.block.RepeaterBlock.DELAY;
        var rot = net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
        t.assertTrue(level.getBlockState(src).getValue(powered),"Capture a real, powered repeater");
        var drawing = ModuleReflect.of(ModuleDrawing.capture(worker, src, src.east()), src);
        var wire = io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SIGNAL_WIRE.get();
        var item = net.minecraft.world.item.Items.REPEATER;
        t.assertTrue(drawing.bill.size()==2 && drawing.bill.contains(new ModuleRule.Cost(wire,1))
                        && drawing.bill.contains(new ModuleRule.Cost(item,1)), "Pay for a physical repeater and one insulated wire");
        worker.getInventory().setItem(9, item.getDefaultInstance());
        worker.getInventory().setItem(10, wire.getDefaultInstance());
        level.setBlockAndUpdate(pin.below(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        t.assertValueEqual(new ModulePlacement(worker,drawing,pin,rot).issue,ModuleIssue.SUPPORT,
                "Blueprint warns about the unsupported repeater before purchase");
        var blocks=net.minecraft.world.level.block.Blocks.STONE;
        level.setBlockAndUpdate(pin.below(),blocks.defaultBlockState());
        var copy=new ModulePlacement(worker,drawing,pin,rot);
        t.assertValueEqual(copy.issue,ModuleIssue.CLEAR,"Rotated and mirrored installation on the floor");
        copy.build();
        var state=level.getBlockState(pin);
        t.assertTrue(!state.getValue(powered) && !state.getValue(net.minecraft.world.level.block.RepeaterBlock.LOCKED)
                && state.getValue(facing)==NORTH && state.getValue(delay)==2,
                "Install the physical delay and handedness, not the original live pulse or lock");
        t.assertTrue(worker.getInventory().countItem(item)==0 && worker.getInventory().countItem(wire)==0
                        && Conduits.get(level,pin.north()).signal(0)==0,"Construction charges once and never prints a live signal");
    }

    /// At the end of a fifteen-cell run, a correctly oriented vanilla repeater
    /// regenerates the signal using its own scheduled delay. A side pin stays dark.
    private static void repeater(GameTestHelper test) {
        var level = test.getLevel();
        var blocks = net.minecraft.world.level.block.Blocks.REPEATER;
        var facing = net.minecraft.world.level.block.DiodeBlock.FACING;
        var source = new BlockPos(0,6,1);
        for (int x=1;x<=8;x++) mount(test,new BlockPos(x,6,1),wire(1,3,8,WEST,x==8?SOUTH:EAST));
        mount(test,new BlockPos(8,6,2),wire(1,3,8,NORTH,SOUTH));
        for (int x=8;x>=3;x--) mount(test,new BlockPos(x,6,3),wire(1,3,8,x==8?NORTH:EAST,WEST));
        var relay = new BlockPos(2,6,3);
        var tail = test.absolutePos(relay.east());
        test.setBlock(relay.below(),net.minecraft.world.level.block.Blocks.STONE);
        test.setBlock(relay,blocks.defaultBlockState().setValue(facing,NORTH));
        mount(test,relay.west(),wire(1,3,8,EAST,SOUTH));
        mount(test,relay.west().south(),wire(1,3,8,NORTH,SOUTH));
        var far = test.absolutePos(relay.west().south());
        test.setBlock(source,net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK);
        SignalLanes.settle(level);
        test.assertValueEqual(Conduits.get(level,tail).signal(0),1,"Full strength reaches fifteen cells, no farther");
        test.assertValueEqual(level.getSignal(tail,EAST),0,"Insulated line cannot drive a repeater's side");
        var seated=blocks.defaultBlockState().setValue(facing,EAST)
                .setValue(net.minecraft.world.level.block.RepeaterBlock.DELAY,2);
        test.setBlock(relay,seated);
        test.assertValueEqual(level.getSignal(tail,EAST),1,"Rear pin can read the selected conductor");
        test.assertTrue(!level.hasNeighborSignal(tail.north()),"No adjacent redstone block is energized by the carrier");
        // Toggle at the source so the repeater receives a real on-edge after installation.
        test.setBlock(source,net.minecraft.world.level.block.Blocks.AIR);
        SignalLanes.settle(level);
        test.startSequence()
                .thenExecuteAfter(9,()->{
                    test.setBlock(source,net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK);
                    SignalLanes.settle(level);
                    test.assertValueEqual(Conduits.get(level,far).signal(0),0,"The repeater's configured delay is respected");
                })
                .thenExecuteAfter(8,()->{
                    copyRelay(test,relay);
                    test.assertValueEqual(Conduits.get(level,far).signal(0),14,"Distant factory receives the regenerated signal");
                    test.setBlock(source,net.minecraft.world.level.block.Blocks.AIR);
                })
                .thenExecuteAfter(12,()->test.assertValueEqual(Conduits.get(level,far).signal(0),0,
                        "Breaking the distant source releases the receiving line"))
                .thenSucceed();
    }

    private static void check(GameTestHelper test) {
        crossing(test);
        parallel(test);
        sameFace(test);
        controls(test);
        restock(test);
        repeater(test);
    }
}
