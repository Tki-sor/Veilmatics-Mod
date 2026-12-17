package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.MEDIUM;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.WATER;
import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Rotation.CLOCKWISE_90;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock.Joint;
import io.github.tki_sor.veilmatics.server.ModuleRule.Site;
import io.github.tki_sor.veilmatics.server.ModuleRule.Source;
import io.github.tki_sor.veilmatics.simulation.BranchBeam;
import io.github.tki_sor.veilmatics.simulation.DoseRegister;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import io.github.tki_sor.veilmatics.simulation.WaterSketch;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Kind;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Weather;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class WaterModuleGameTests {
    private static final WaterModules RULE = new WaterModules();
    private static final Identifier TURN = id("hydraulic_drawing");
    private static final Identifier CUT = id("hydraulic_cut");
    private static final Identifier SEAM = id("hydraulic_rain_seam");
    private static final Identifier ROOF = id("hydraulic_rain_trace");
    private static final Identifier LEDGER = id("hydraulic_water_ledger");
    private static final Identifier JACKET = id("hydraulic_furnace_survey");
    private static final Identifier BRIDGE = id("hydraulic_bare_return");
    private static final Identifier STEPS = id("hydraulic_walkway");
    private static final Identifier STACK = id("hydraulic_tower_purchase");
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(TURN, WaterModuleGameTests::turn);
            registry.register(CUT, WaterModuleGameTests::cut);
            registry.register(SEAM, WaterModuleGameTests::seam);
            registry.register(ROOF, RoofServiceCheck::verify);
            registry.register(LEDGER, WaterModuleGameTests::ledger);
            registry.register(JACKET, WaterModuleGameTests::jacket);
            registry.register(BRIDGE, WaterModuleGameTests::returns);
            registry.register(STEPS, WaterModuleGameTests::steps);
            registry.register(STACK, WaterModuleGameTests::stack);
        });
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TURN);
        for (var key : List.of(TURN,CUT,STACK,STEPS,BRIDGE,ROOF,SEAM,LEDGER,JACKET)) {
            var data = new TestData<>(environment, id("workshop_test"), 100, 0, true);
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key), data));
        }
    }

    private record Plan(Map<BlockPos, BlockState> states, Map<BlockPos, MachinePorts> ports,
                        Map<BlockPos, ModuleRule.Note> notes) implements ModuleRule.Draft {
        Plan() { this(new HashMap<>(), new HashMap<>(), new HashMap<>()); }
        public ModuleRule.Note plannedNote(BlockPos pos) { return notes.getOrDefault(pos, ModuleRule.Note.EMPTY); }
        public @Nullable BlockState planned(BlockPos pos) { return states.get(pos); }
        public @Nullable MachinePorts plannedPorts(BlockPos pos) { return ports.get(pos); }
        Site move(ServerLevel level, BlockPos from, BlockPos to) {
            var old = level.getBlockState(from);
            var source = new Source(level, from, old, MachinePorts.resolve(level, from, old), p -> false);
            var shell = RULE.rotate(RULE.shell(old), CLOCKWISE_90);
            states.put(to, shell);
            notes.put(to, RULE.read(source));
            return new Site(level, to, shell, notes.get(to), CLOCKWISE_90, ports.get(to), this);
        }
    }

    private static void fill(GameTestHelper t, BlockPos tap, int amount) {
        var handler = t.getLevel().getCapability(Capabilities.Fluid.BLOCK, tap, UP);
        t.assertTrue(handler != null, "real inlet");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(handler.insert(0, FluidResource.of(Fluids.WATER), amount, tx), amount, "measured refill");
            tx.commit();
        }
    }

    private static void tank(GameTestHelper t, BlockPos pos, Direction mouth) {
        var level = t.getLevel();
        var state = SURGE_TANK.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        t.assertTrue(MachinePorts.resolve(level,pos,state).with(WATER,mouth).write(level,pos,state), "route tank");
    }

    /// The same purchase path as the workshop, with a short cut through
    /// the height range and a fully rotated collector on an empty site.
    private static void stack(GameTestHelper t) {
        var level = t.getLevel();
        var from = t.absolutePos(new BlockPos(2, 1, 2));
        var to = from.east(4);
        var old = from.east(3).south(4);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "reservoir"));
        player.setPos(Vec3.atBottomCenterOf(from.east(2).south(2)));
        WorkshopReach.apply(player, NORTH);
        tank(t, from, EAST);
        var riser = RISER_GLASS.get().defaultBlockState();
        var pipe = FLUID_PIPE.get().defaultBlockState();
        level.setBlockAndUpdate(from.above(), riser);
        level.setBlockAndUpdate(from.above(2), RAIN_CROWN.get().defaultBlockState());
        level.setBlockAndUpdate(from.east().above(2), RAIN_TROUGH.get().defaultBlockState()
                .setValue(RainTroughBlock.FACING, WEST));
        level.setBlockAndUpdate(from.east(), pipe);
        FluidPipeBlock.refreshMachinePorts(level, from.east(), pipe);
        fill(t, from.east(), 17_750);
        t.assertTrue(ProcessBuffer.adjustValve(level, from, 1), "Keep one bucket");
        var pattern = ModuleDrawing.capture(player, from, from.east().above(2));
        var baseOnly = ModuleDrawing.capture(player, from, from);
        t.assertValueEqual(pattern.parts.size(), 5, "Foot, course, collector, roof tile and pipe");
        t.assertValueEqual(new ModulePlacement(player, pattern, to, CLOCKWISE_90).issue,
                ModuleIssue.STOCK, "No tower before all five parts are paid");
        int slot = 9;
        for (var cost : pattern.bill)
            player.getInventory().setItem(slot++, new ItemStack(cost.item(), cost.count()));

        tank(t, old, WEST);
        level.setBlockAndUpdate(old.above(), riser);
        level.setBlockAndUpdate(old.west(), pipe);
        FluidPipeBlock.refreshMachinePorts(level, old.west(), pipe);
        fill(t, old.west(), 16_750);
        level.removeBlock(old.west(), false);
        level.removeBlock(old, false);
        t.assertValueEqual(ProcessBuffer.water(level, old.above()), 750, "Detached glass keeps its water");
        var rejected = new ModulePlacement(player, baseOnly, old, CLOCKWISE_90);
        t.assertValueEqual(rejected.issue, ModuleIssue.CROSSED, "Do not adopt a dangling tank");
        t.assertTrue(level.isEmptyBlock(old) && new ModuleStock(player, pattern.bill).missing == 0,
                "Refused survey neither spends nor installs");
        var build = new ModulePlacement(player, pattern, to, CLOCKWISE_90);
        t.assertValueEqual(build.issue, ModuleIssue.CLEAR, "Full tower on clean pad");
        build.build();
        t.assertTrue(player.getInventory().isEmpty(), "Exact payment");
        t.assertValueEqual(ProcessBuffer.water(level, to) + ProcessBuffer.water(level, to.above()),
                0, "No duplicate liquid");
        t.assertValueEqual(ProcessBuffer.valve(level, to).floorBuckets(), 1, "Copied reserve");
        var tile = to.south().above(2);
        t.assertValueEqual(level.getBlockState(tile).getValue(RainTroughBlock.FACING), NORTH,
                "Roof falls towards its rotated drain");
        t.assertValueEqual(RainTroughBlock.drain(level, tile), to.above(2), "Gravity reaches the new collector");
        fill(t, to.south(), 16_375);
        t.assertValueEqual(ProcessBuffer.water(level, to.above()), 375, "Water comes from the new inlet");
        t.assertValueEqual(ProcessBuffer.water(level, from.above()), 1_750, "Source undisturbed");
        t.assertValueEqual(ProcessBuffer.water(level, old.above()), 750, "Detached tank still separate");
        WorkshopReach.apply(player, null);
        t.succeed();
    }

    /// A copy with a dry lower inlet and an upper feed in a rack. Neither an
    /// unused parallel bore nor an inset on the wrong side is another furnace.
    private static void jacket(GameTestHelper t) {
        var level = t.getLevel();
        var base = t.absolutePos(new BlockPos(6,1,5));
        var body = BLAST_FOUNDRY.get().defaultBlockState();
        level.setBlockAndUpdate(base,body);
        t.assertTrue(MachinePorts.resolve(level,base,body).with(WATER,WEST).write(level,base,body),"set lower water inlet west");
        for (int i = 1; i <= 2; ++i) {
            var at = base.above(i);
            level.setBlockAndUpdate(at,BLAST_SECTION.get().preview(level,at));
        }
        for (var d : List.of(WEST,NORTH,SOUTH)) {
            var at = base.above().relative(d);
            level.setBlockAndUpdate(at,BLAST_STOVE.get().preview(level,at,d));
        }
        for (var d : List.of(WEST,NORTH)) {
            var at = base.above(2).relative(d);
            level.setBlockAndUpdate(at,INDUCTION_COIL.get().preview(level,at,d));
        }
        var rack = base.above(2).west(2);
        var center = new LoomPart(4,LoomPart.Kind.WATER,8,8,8,48,0,63,63,true);
        var separate = new LoomPart(5,LoomPart.Kind.WATER,8,3,3,48,0,63,63,true);
        var cable = new LoomPart(6,LoomPart.Kind.CABLE,8,13,13,48,0,63,63,true);
        t.assertTrue(Conduits.set(level,rack,List.of(center,separate,cable),false),"install three live tracks");
        var pump = rack.west();
        var state = RIVER_PUMP.get().defaultBlockState();
        level.setBlockAndUpdate(pump,state);
        t.assertTrue(MachinePorts.resolve(level,pump,state).with(MachinePorts.Role.PRODUCT,EAST).write(level,pump,state),"aim pump at rack");
        var player = new FakePlayer(level,new GameProfile(UUID.randomUUID(),"waterworks"));
        player.setPos(Vec3.atBottomCenterOf(base.south(2).above()));
        WorkshopReach.apply(player,NORTH);
        var from = base.west(3).north();
        var end = base.south().above(2);
        var graph = WaterDrawing.compile(ModuleDrawing.capture(player,from,end));
        var lines = graph.circuits(new java.util.BitSet());
        t.assertValueEqual(lines.size(),1,"only the supported outer jacket feeds this furnace");
        var line = lines.getFirst();
        t.assertTrue(line.pumps() == 1 && line.bores() == 1 && line.loads() == 1 && !line.variable(),
                "do not merge the two water bores or the power lead: "+line);
        t.assertTrue(line.members().stream().map(graph.nodes()::get).anyMatch(n -> n.laneId()==4)
                && line.members().stream().map(graph.nodes()::get).noneMatch(n -> n.laneId()==5),"show the actually mated lumen");
        t.assertValueEqual(graph.budget(line,Weather.NOON,true,false).draw(),7500,"real modular batch demand");
        t.assertValueEqual((int)graph.nodes().stream().filter(n -> n.kind()==Kind.JACKET).count(),1,"north jacket is not a water port");
        t.assertTrue(Conduits.set(level,rack,List.of(center.withSides(bit(WEST)),separate.withSides(bit(WEST)),cable),false),"cap both east mouths");
        var isolated = WaterDrawing.compile(ModuleDrawing.capture(player,from,end)).circuits(new java.util.BitSet());
        t.assertValueEqual(isolated.size(),2,"supply and furnace separate when both mouths are capped");
        t.succeed();
    }

    /// One real captured roof, a two-way trial and a river pump on a different main.
    private static void ledger(GameTestHelper t) {
        var level = t.getLevel();
        var from = t.absolutePos(new BlockPos(1, 1, 1));
        var base = from.east(2).south(2);
        var end = from.east(5).south(4).above(3);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "waterdesk"));
        player.setPos(Vec3.atBottomCenterOf(base.north().east().above()));
        WorkshopReach.apply(player, NORTH);
        tank(t, base, EAST);
        t.assertTrue(ProcessBuffer.adjustValve(level, base, 3), "three buckets on hold");
        level.setBlockAndUpdate(base.above(), RISER_GLASS.get().defaultBlockState());
        level.setBlockAndUpdate(base.above(2), RAIN_CROWN.get().defaultBlockState());
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (dx == 0 && dz == 0) continue;
            var face = dz < 0 ? SOUTH : dz > 0 ? NORTH : dx > 0 ? WEST : EAST;
            level.setBlockAndUpdate(base.offset(dx,2,dz), RAIN_TROUGH.get().defaultBlockState()
                    .setValue(RainTroughBlock.FACING, face));
        }
        var stop = base.east(2);
        var pipe = FLUID_PIPE.get().defaultBlockState();
        level.setBlockAndUpdate(base.east(), pipe);
        level.setBlockAndUpdate(stop, SHUTTLE_VALVE.get().defaultBlockState()
                .setValue(ShuttleValveBlock.COMMON, WEST).setValue(ShuttleValveBlock.REST, EAST)
                .setValue(ShuttleValveBlock.SHIFT, SOUTH));
        for (var out : List.of(EAST, SOUTH)) {
            var target = stop.relative(out);
            var cell = ELECTROLYSIS_CELL.get().defaultBlockState();
            level.setBlockAndUpdate(target, cell);
            t.assertTrue(MachinePorts.resolve(level,target,cell).with(MEDIUM,out.getOpposite())
                    .write(level,target,cell), "turn the medium port towards its valve");
        }
        level.setBlockAndUpdate(from, RIVER_PUMP.get().defaultBlockState());
        FluidPipeBlock.refreshMachinePorts(level, base, level.getBlockState(base));
        FluidPipeBlock.refreshMachinePorts(level, stop, level.getBlockState(stop));
        t.assertValueEqual(PipeCut.links(level.getBlockState(base.east())), bit(WEST) | bit(EAST), "seat both couplings");
        var layout = ModuleDrawing.capture(player, from, end);
        var graph = WaterDrawing.compile(layout);
        var thrown = new java.util.BitSet();
        int first = -1;
        for (int trial = 0; trial < 2; trial++) {
            var circuits = graph.circuits(thrown);
            t.assertValueEqual(circuits.size(), 3, "do not cancel shortages across a closed port " + graph);
            var wet = circuits.stream().filter(c -> c.tanks() == 1).findFirst().orElseThrow();
            t.assertTrue(wet.bores() == 2 && wet.loads() == 1 && wet.area() == 25
                    && wet.capacity() == 24_000 && wet.locked() == 3_000, "course, hold, directed gutters and valve");
            var dry = graph.budget(wet, Weather.NOON, true, true);
            t.assertTrue(dry.pump() == 0 && dry.draw() == 7500 && dry.seconds() == 168, "21 B above reserve");
            t.assertValueEqual(graph.budget(wet, Weather.RAIN, true, false).balance(), 22500, "500 mB/s less 125");
            for (int i : wet.members()) {
                var node = graph.nodes().get(i);
                if (node.kind() == Kind.VALVE) thrown.set(node.slot());
                if (node.kind() == Kind.WORK) {
                    if (trial == 0) first = node.slot();
                    else t.assertTrue(first >= 0 && node.slot() != first, "throw changes the supplied arm");
                }
            }
        }
        var wire = io.netty.buffer.Unpooled.buffer();
        try {
            var packet = new ModuleWaterNet.Reply(20, 11L, graph);
            ModuleWaterNet.Reply.CODEC.encode(wire, packet);
            t.assertValueEqual(ModuleWaterNet.Reply.CODEC.decode(wire), packet, "water sketch codec");
            t.assertTrue(!wire.isReadable(), "bounded single reply");
        } finally {
            wire.release();
        }
        level.removeBlock(base.west().above(2), false);
        var cut = WaterDrawing.compile(ModuleDrawing.capture(player, end, from));
        t.assertValueEqual(cut.circuits(thrown).stream().mapToInt(WaterSketch.Circuit::area).sum(), 15,
                "negative survey span and ten lost gutters");
        t.assertValueEqual(graph.circuits(thrown).stream().mapToInt(WaterSketch.Circuit::area).sum(), 25,
                "old drawing remains immutable");
        t.assertValueEqual(ProcessBuffer.water(level, base), 0, "never fill the real tank");
        t.succeed();
    }

    private static void turn(GameTestHelper t) {
        var level = t.getLevel();
        var a = t.absolutePos(new BlockPos(2,1,2));
        var b = t.absolutePos(new BlockPos(8,1,5));
        var pipe = FLUID_PIPE.get().defaultBlockState();
        level.setBlockAndUpdate(a.west(), pipe);
        level.setBlockAndUpdate(a, pipe);
        tank(t,a.east(),WEST);
        level.setBlockAndUpdate(a.east().above(), RISER_GLASS.get().defaultBlockState());
        level.setBlockAndUpdate(a.east().above(2), RAIN_CROWN.get().defaultBlockState());
        level.setBlockAndUpdate(a.above(), DOSE_METER.get().defaultBlockState().setValue(DoseMeterBlock.FACING, DOWN));
        level.setBlockAndUpdate(a.south(), FLOW_VANE.get().defaultBlockState().setValue(PipePickupBlock.FACING, NORTH));
        level.setBlockAndUpdate(a.east(2), FLOAT_SWITCH.get().defaultBlockState().setValue(FloatSwitchBlock.FACING, WEST));
        t.assertTrue(ProcessBuffer.adjustValve(level, a.east(), 2), "keep first two buckets");
        var dial = (DoseMeter)level.getBlockEntity(a.above());
        dial.setScale(level, DoseRegister.Scale.QUARTER);
        var contact = (FloatSwitch)level.getBlockEntity(a.east(2));
        var setting = new FloatContact(2, 9, false, true);
        contact.fitStops(level, setting);
        var vane = (FlowVane)level.getBlockEntity(a.south());
        vane.setThroat(level, EAST.ordinal(), VaneWindow.Trip.BACKFLOW);
        FluidPipeBlock.refreshMachinePorts(level,a.west(),pipe);
        fill(t,a.west(),18_750);
        t.assertValueEqual(dial.total(false),18_750L,"source quantity");
        t.assertValueEqual(dial.pending(),75L,"source contacts");
        t.assertValueEqual(ProcessBuffer.water(level,a.east().above()),2_750,"upper course");

        // Re-use the source as a pattern at 90 degrees. The proposed outlet
        // shares a trench with an unrelated filled line, one block east.
        level.setBlockAndUpdate(b.east(),pipe);
        tank(t,b.east(2),WEST);
        fill(t,b.east(),1_500);
        level.setBlockAndUpdate(b.north(), pipe);
        var hot = b.north(2);
        var quench = ROCK_CONDENSER.get().defaultBlockState();
        level.setBlockAndUpdate(hot,quench);
        t.assertTrue(MachinePorts.resolve(level,hot,quench).with(MEDIUM,SOUTH).write(level,hot,quench), "empty hot sleeve");
        var plan = new Plan();
        plan.ports.put(b.south(),new MachinePorts(PortStencil.TANK,NORTH,0).with(WATER,NORTH));
        var parts = List.of(plan.move(level,a,b), plan.move(level,a.east(),b.south()),
                plan.move(level,a.east().above(),b.south().above()),
                plan.move(level,a.east().above(2),b.south().above(2)),
                plan.move(level,a.above(),b.above()), plan.move(level,a.south(),b.west()),
                plan.move(level,a.east(2),b.south(2)));
        var lead = parts.getFirst();
        t.assertValueEqual(RULE.conflict(lead),bit(NORTH),"refuse empty lava header; side can be isolated");
        t.assertTrue(level.getBlockState(b).isAir(),"preview is read only");
        t.assertValueEqual(ProcessBuffer.water(level,b.east(2)),1_500,"unrelated reserve unchanged");
        t.assertTrue(!RULE.complete(new Source(level,a.east().above(),level.getBlockState(a.east().above()),
                null,p -> false)), "cannot buy a floating riser");
        tank(t,hot,SOUTH);
        var preview = RULE.place(lead);
        t.assertValueEqual(preview.getValue(FluidPipeBlock.JOINT),Joint.SKIP_EAST,"leave adjacent header alone");
        t.assertValueEqual(PipeCut.links(preview),bit(NORTH) | bit(SOUTH),
                "unbuilt tower and existing inlet both appear in the preview");
        for (var part : parts) {
            t.assertTrue(RULE.valid(part) && RULE.conflict(part) == 0,"supported and compatible");
            level.setBlockAndUpdate(part.pos(),RULE.place(part));
        }
        t.assertTrue(plan.ports.get(b.south()).write(level,b.south(),level.getBlockState(b.south())), "rotated port");
        for (var part : parts) t.assertTrue(RULE.install(part), "controls without stock");
        for (var part : parts) RULE.ready(part);
        t.assertValueEqual(ProcessBuffer.water(level,b.south())+ProcessBuffer.water(level,b.south().above()),0,"new dry tower");
        t.assertValueEqual(ProcessBuffer.valve(level,b.south()).floorBuckets(),2,"copied reserve, not water");
        t.assertTrue(!FluidPipeBlock.coupled(level.getBlockState(b.east()),WEST),"prevent old side tap");
        var target = (DoseMeter)level.getBlockEntity(b.above());
        var eye = (FlowVane)level.getBlockEntity(b.west());
        t.assertValueEqual(target.total(false) + target.total(true) + target.pending(),0L,"no phantom doses");
        t.assertValueEqual(target.stepMb(),250,"copied range");
        t.assertValueEqual(eye.throat(),SOUTH.ordinal(),"rotated vane");
        t.assertValueEqual(eye.trip(),VaneWindow.Trip.BACKFLOW,"alarm mode");
        t.assertValueEqual(((FloatSwitch)level.getBlockEntity(b.south(2))).setting(),setting,"dogs");
        fill(t,b.north(),2_000);
        t.assertValueEqual(ProcessBuffer.water(level,hot),1_000,"connected reserve");
        t.assertValueEqual(ProcessBuffer.water(level,b.south()),1_000,"commissioned copy");
        t.assertValueEqual(ProcessBuffer.water(level,b.east(2)),1_500,"old line is isolated");
        t.assertValueEqual(target.total(false),1_000L,"only its new branch");
        t.assertValueEqual(dial.pending(),75L,"original undisturbed");
        t.succeed();
    }

    /// Drive a survival player's own step solver, not a shape-height proxy.
    /// Two flights plus the flush grate reproduce the roof landing in miniature.
    private static void steps(GameTestHelper t) {
        var level = t.getLevel();
        var from = t.absolutePos(new BlockPos(6, 1, 5));
        var walker = t.makeMockPlayer(GameType.SURVIVAL);
        var rule = new StructureModules();
        var grate = SERVICE_DECK.get().defaultBlockState();
        level.setBlockAndUpdate(from.below(), grate);
        for (var up : Direction.Plane.HORIZONTAL) {
            var flight = GALLERY_STEPS.get().defaultBlockState().setValue(GalleryStepsBlock.FACING, up);
            var shell = rule.shell(flight.setValue(BlockStateProperties.WATERLOGGED, true));
            t.assertTrue(rule.matches(flight) && shell == flight
                    && rule.rotate(shell, CLOCKWISE_90).getValue(GalleryStepsBlock.FACING) == up.getClockWise(),
                    "旋转只保留梯段朝向，不拷贝积水");
            t.assertTrue(rule.removable(new Source(level, from, flight, null, p -> true))
                    && !rule.removable(new Source(level, from, flight.setValue(BlockStateProperties.WATERLOGGED, true),
                    null, p -> true)), "only dry steps return to the kit");
            level.setBlockAndUpdate(from.relative(up), flight);
            level.setBlockAndUpdate(from.relative(up, 2).above(), flight);
            level.setBlockAndUpdate(from.relative(up, 3).above(), grate);

            walker.setPos(Vec3.atBottomCenterOf(from));
            walker.setOnGround(true);
            for (int sign : new int[] {1, -1}) {
                var stride = new Vec3(up.getStepX() * sign / 8.0, -0.16, up.getStepZ() * sign / 8.0);
                for (int i = 0; i < 24; i++) {
                    double last = walker.getY();
                    walker.move(MoverType.SELF, stride);
                    t.assertTrue(Math.abs(walker.getY() - last) <= 0.5001, "每级不超过半格");
                }
                // Feet leave a tread only once the whole 0.6-wide body
                // clears it. Give gravity time to settle the last half step.
                if (sign < 0) for (int i = 0; i < 3; i++) walker.move(MoverType.SELF, new Vec3(0, -0.16, 0));
                var dest = sign > 0 ? from.relative(up, 3).above(2) : from;
                t.assertTrue(walker.position().distanceTo(Vec3.atBottomCenterOf(dest)) < 0.001,
                        "无跳跃往返栈桥 " + up + " " + sign + " " + walker.position());
            }
        }
        t.succeed();
    }

    /// Two adjacent *complete* circuits are legal. A single arrow across the
    /// drawing boundary, including an arrow on the old roof, is not.
    private static void seam(GameTestHelper t) {
        var level = t.getLevel();
        var p = t.absolutePos(new BlockPos(5, 2, 5));
        var trough = RAIN_TROUGH.get().defaultBlockState();
        var crown = RAIN_CROWN.get().defaultBlockState();
        var blueprint = trough.setValue(RainTroughBlock.FACING, NORTH);
        for (var turn : Rotation.values()) {
            var out = turn.rotate(NORTH);
            var flank = out.getClockWise();
            var facing = RULE.rotate(blueprint, turn);
            var drawing = new Plan();
            drawing.states.put(p, facing);
            var part = new Site(level, p, facing, ModuleRule.Note.EMPTY, turn, null, drawing);
            var q = p.relative(out);
            var neighbour = p.relative(flank);
            var parallel = trough.setValue(RainTroughBlock.FACING, out);
            level.setBlockAndUpdate(neighbour, parallel);
            level.setBlockAndUpdate(q.above(), crown);
            t.assertValueEqual(RULE.conflict(part), 0, "separate roofs / high drain " + turn);
            level.setBlockAndUpdate(q, crown);
            t.assertValueEqual(RULE.conflict(part), bit(out), "foreign drain " + turn);
            level.setBlockAndUpdate(q, parallel);
            level.setBlockAndUpdate(neighbour, trough.setValue(RainTroughBlock.FACING, flank.getOpposite()));
            t.assertValueEqual(RULE.conflict(part), bit(out) | bit(flank), "both directions " + turn);
            level.removeBlock(q, false);
            drawing.states.put(q, crown);
            t.assertValueEqual(RULE.conflict(part), bit(flank), "internal drain / external elbow " + turn);
            drawing.states.put(p, crown);
            drawing.states.put(p.below(), SURGE_TANK.get().defaultBlockState());
            var cap = new Site(level, p, crown, ModuleRule.Note.EMPTY, turn, null, drawing);
            t.assertTrue(RULE.valid(cap), "own tank");
            t.assertValueEqual(RULE.conflict(cap), bit(flank), "new drain captures existing stream " + turn);
            t.assertTrue(level.isEmptyBlock(p), "checking a seam must not buy a part");
            level.removeBlock(neighbour, false);
            level.removeBlock(q.above(), false);
        }
        t.succeed();
    }

    /// Nothing in the installed U bend has a hot or a cold terminal.
    /// Adding both at once must be evaluated before the first block goes down.
    private static void returns(GameTestHelper t) {
        var level = t.getLevel();
        var pad = t.absolutePos(new BlockPos(6, 1, 5));
        var hose = FLUID_PIPE.get().defaultBlockState();
        var jacket = ROCK_CONDENSER.get().defaultBlockState();
        var cross = SADDLE_PIPE.get().defaultBlockState();
        for (var turn : Rotation.values()) {
            var left = turn.rotate(WEST);
            var right = turn.rotate(EAST);
            var nose = turn.rotate(NORTH);
            var row = pad.relative(nose);
            var bend = List.of(pad.relative(left), row.relative(left), row, row.relative(right), pad.relative(right));
            for (var pos : bend) level.setBlockAndUpdate(pos, hose);
            var drawing = new Plan();
            var hot = MachinePorts.resolve(level, pad, jacket).with(WATER,left).with(MEDIUM,right);
            drawing.states.put(pad, jacket);
            drawing.ports.put(pad, hot);
            var proposed = new Site(level, pad, jacket, ModuleRule.Note.EMPTY, turn, hot, drawing);
            int both = bit(left) | bit(right);
            t.assertValueEqual(WaterModules.terminalConflict(proposed), both, "bare return would join unlike ports " + turn);
            t.assertTrue(level.isEmptyBlock(pad), "survey never commits a shell");
            level.setBlockAndUpdate(row.relative(left), cross);
            t.assertValueEqual(WaterModules.terminalConflict(proposed), 0, "separated bores are legal " + turn);
            level.setBlockAndUpdate(row.relative(left), hose);
            var cold = hot.with(MEDIUM, left);
            drawing.ports.put(pad, cold);
            t.assertValueEqual(WaterModules.terminalConflict(new Site(level, pad, jacket,
                    ModuleRule.Note.EMPTY, turn, cold, drawing)), 0, "overlaid mouth remains water " + turn);

            // Two separate drawn circuits can also reach the same dry
            // external header, even if neither has its machine in the box.
            drawing.states.clear();
            drawing.ports.clear();
            var one = row.relative(nose).relative(left);
            var two = row.relative(nose).relative(right);
            drawing.states.put(one, hose);
            drawing.states.put(two, hose);
            var water = ModuleRule.Note.of(bit(SOUTH), bit(SOUTH), 0);
            var lava = ModuleRule.Note.of(bit(SOUTH), 0, bit(SOUTH));
            var a = new Site(level, one, hose, water, turn, null, drawing);
            var b = new Site(level, two, hose, lava, turn, null, drawing);
            drawing.notes.put(one, water);
            drawing.notes.put(two, lava);
            int seam = bit(nose.getOpposite());
            t.assertValueEqual(RULE.conflict(a), seam, "rotated wet route sees dry return " + turn);
            t.assertValueEqual(RULE.conflict(b), seam, "rotated lava route sees dry return " + turn);
            drawing.notes.put(two, water);
            t.assertValueEqual(RULE.conflict(a), 0, "compatible water header " + turn);
            for (var pos : bend) level.removeBlock(pos, false);
        }
        t.succeed();
    }

    private static void cut(GameTestHelper t) {
        var crown = RAIN_CROWN.get().defaultBlockState();
        for (var phase : RainCrownBlock.Phase.values()) {
            var pattern = RULE.shell(crown.setValue(RainCrownBlock.PHASE, phase).setValue(RainCrownBlock.FLOW, 11));
            var expected = phase == RainCrownBlock.Phase.SHUT ? phase : RainCrownBlock.Phase.DRY;
            t.assertValueEqual(pattern.getValue(RainCrownBlock.PHASE), expected,
                    "copy the manual hatch, never the weather reading");
            t.assertValueEqual(pattern.getValue(RainCrownBlock.FLOW), 0, "no inherited rainfall");
        }
        for (var joint : Joint.values()) {
            for (var rotation : Rotation.values()) {
                var shell = RULE.shell(FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,joint));
                int turned = RULE.rotate(shell,rotation).getValue(FluidPipeBlock.JOINT).mask();
                t.assertValueEqual(turned,ModuleRule.turn(joint.mask(),rotation),"stop follows rotation");
            }
            for (int keep = 0; keep <= 63; keep++) for (int wall = 0; wall <= 63; wall++) {
                if ((keep & ~joint.mask()) != 0 || (keep & wall) != 0) continue;
                var best = PipeCut.restrict(joint,keep,wall);
                int width = -1;
                for (var candidate : Joint.values()) {
                    int mask = candidate.mask();
                    if ((mask & (~joint.mask() | wall)) == 0 && (mask & keep) == keep)
                        width = Math.max(width,Integer.bitCount(mask));
                }
                int picked = best == null ? -1 : Integer.bitCount(best.mask());
                if (picked != width || best != null && ((best.mask() & keep) != keep || (best.mask() & wall) != 0))
                    t.fail("undesigned tap");
            }
        }
        var level = t.getLevel();
        var a = t.absolutePos(new BlockPos(3,1,3));
        var b = t.absolutePos(new BlockPos(8,1,6));
        var arch = SADDLE_PIPE.get().defaultBlockState();
        level.setBlockAndUpdate(a, arch);
        level.setBlockAndUpdate(a.east(), FLUID_PIPE.get().defaultBlockState());
        level.setBlockAndUpdate(a.west(), FLUID_PIPE.get().defaultBlockState());
        var cut = java.util.Set.of(a, a.east(), a.west());
        for (var at : java.util.List.of(a.east(), a.west()))
            level.setBlockAndUpdate(at, FluidPipeBlock.connections(level, at, level.getBlockState(at), java.util.Set.of()));
        for (var at : cut) t.assertTrue(RULE.removable(new Source(level, at, level.getBlockState(at),
                null, cut::contains)), "rack and two independent bores may be recovered together");
        t.assertTrue(!RULE.removable(new Source(level,a,level.getBlockState(a),null,a::equals)),
                "cannot leave either pipe outside a cut");
        var supported = a.east();
        var column = PIPE_STAND.get().defaultBlockState().setValue(PipeStandBlock.FACING, DOWN);
        var rackSeat = PipeStandBlock.support(level, supported, level.getBlockState(supported), DOWN);
        level.setBlockAndUpdate(supported.above(), column.setValue(PipeStandBlock.SEAT, rackSeat));
        level.setBlockAndUpdate(supported.above(2), column);
        var rack = new java.util.HashSet<>(cut);
        rack.add(supported.above());
        rack.add(supported.above(2));
        for (var p : rack) t.assertTrue(RULE.removable(new Source(level, p, level.getBlockState(p),
                null, rack::contains)), "bare tube and both dry brackets form one removable rack");
        t.assertTrue(!RULE.removable(new Source(level, supported, level.getBlockState(supported), null, cut::contains)),
                "no orphaned support");
        rack.remove(supported.above(2));
        t.assertTrue(!RULE.removable(new Source(level, supported.above(), level.getBlockState(supported.above()),
                null, rack::contains)), "do not split the second post");
        rack.add(supported.above(2));
        t.assertTrue(!RULE.removable(new Source(level, supported.above(2),
                column.setValue(BlockStateProperties.WATERLOGGED, true), null, rack::contains)), "do not drain a wet post");
        level.setBlockAndUpdate(supported.above(3),
                LINE_SEMAPHORE.get().defaultBlockState().setValue(LineSemaphoreBlock.FACING, DOWN));
        t.assertTrue(!RULE.removable(new Source(level, supported.above(2), level.getBlockState(supported.above(2)),
                null, rack::contains)), "a dark semaphore may still be connected");
        for (int h = 3; h > 0; h--) level.removeBlock(supported.above(h), false);
        var gauge = DOSE_METER.get().defaultBlockState().setValue(DoseMeterBlock.FACING, DOWN);
        level.setBlockAndUpdate(a.above(), gauge);
        t.assertTrue(!RULE.removable(new Source(level,a,level.getBlockState(a),null,cut::contains)),
                "leave a clamped meter undisturbed");
        level.removeBlock(a.above(),false);
        try (var tx = Transaction.openRoot()) {
            t.assertTrue(!RULE.removable(new Source(level,a,level.getBlockState(a),null,cut::contains)),
                    "the transfer may still roll back");
        }
        tank(t,a.west(2), EAST);
        t.assertTrue(!RULE.removable(new Source(level,a.west(),level.getBlockState(a.west()),null,p -> true)),
                "a quiet supply is not a detached rack");
        t.assertTrue(!RULE.removable(new Source(level,a.west(2),level.getBlockState(a.west(2)),null,p -> true)),
                "no implicit tank evacuation");
        level.setBlockAndUpdate(a.north(), FLUID_PIPE.get().defaultBlockState());
        level.setBlockAndUpdate(a.south(), FLUID_PIPE.get().defaultBlockState());
        var quench = ROCK_CONDENSER.get().defaultBlockState();
        var sleeve = a.south(2);
        level.setBlockAndUpdate(sleeve,quench);
        t.assertTrue(MachinePorts.resolve(level,sleeve,quench).with(MEDIUM,NORTH).write(level,sleeve,quench),"hot side");
        level.setBlockAndUpdate(b.east(),FLUID_PIPE.get().defaultBlockState());
        tank(t,b.east(2),WEST);
        var plan = new Plan();
        var rotated = plan.move(level,a,b);
        t.assertValueEqual(RULE.conflict(rotated),bit(EAST),"the rotating hot lane cannot meet cold supply");
        t.assertValueEqual(PipeCut.links(RULE.place(rotated)),bit(EAST),"do not draw a neck at an air cut");
        t.assertTrue(arch.getValue(SaddlePipeBlock.OVER) != rotated.state().getValue(SaddlePipeBlock.OVER), "upper lane turns");

        level.setBlockAndUpdate(a.above(), SPLIT_YOKE.get().defaultBlockState().setValue(PipePickupBlock.FACING,DOWN));
        var arm = (SplitYoke)level.getBlockEntity(a.above());
        arm.setChoice(level,NORTH.ordinal() | EAST.ordinal() << 3,BranchBeam.Ratio.THREE_TWO);
        var sensor = plan.move(level,a.above(),b.above());
        level.setBlockAndUpdate(sensor.pos(),RULE.place(sensor));
        t.assertTrue(RULE.install(sensor),"install ratio");
        var copy = (SplitYoke)level.getBlockEntity(sensor.pos());
        t.assertValueEqual(copy.choice(),EAST.ordinal() | SOUTH.ordinal() << 3, "named arms rotate together");
        t.assertValueEqual(copy.ratio(),BranchBeam.Ratio.THREE_TWO,"ratio");
        t.succeed();
    }
}
