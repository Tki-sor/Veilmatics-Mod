package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Copy a loaded line on a quarter turn. Hardware and orders may move to the
/// new site; a live transaction, key, pulse or freight may not.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class FreightCopyTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "module_freight_copy");
    private static final Identifier MAST_ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "module_freight_risers");
    private static final LiftModules RULE = new LiftModules();

    private FreightCopyTest() {}

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ID, t -> run(t, false));
            registry.register(MAST_ID, t -> run(t, true));
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var key : List.of(ID, MAST_ID)) {
            var data = new TestData<>(event.registerEnvironment(key), template, 80, 0, true);
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key), data));
        }
    }

    private static final class Plan implements ModuleRule.Draft {
        final LinkedHashMap<BlockPos, ModuleRule.Site> parts = new LinkedHashMap<>();

        Plan(GameTestHelper t, List<BlockPos> selection, BlockPos anchor) {
            var level = t.getLevel();
            var turn = Rotation.CLOCKWISE_90;
            for (var here : selection) {
                var state = level.getBlockState(here);
                var src = new ModuleRule.Source(level, here, state, null, selection::contains);
                t.assertTrue(RULE.matches(state) && RULE.complete(src), "invalid source " + here);
                var there = anchor.offset(here.subtract(selection.getFirst()).rotate(turn));
                parts.put(there, new ModuleRule.Site(level, there, RULE.rotate(RULE.shell(state), turn),
                        RULE.read(src), turn, null, this));
            }
        }

        @Override public BlockState planned(BlockPos pos) {
            var part = parts.get(pos);
            return part == null ? null : part.state();
        }
        @Override public MachinePorts plannedPorts(BlockPos pos) { return null; }
        @Override public ModuleRule.Note plannedNote(BlockPos pos) { return parts.get(pos).note(); }

        void build(GameTestHelper t) {
            for (var part : parts.values())
                t.assertTrue(RULE.valid(part) && RULE.conflict(part) == 0, "obstructed " + part.pos());
            for (var part : parts.values())
                part.level().setBlock(part.pos(), RULE.place(part), Block.UPDATE_ALL);
            for (var part : parts.values())
                t.assertTrue(RULE.install(part), "settings " + part.pos());
            for (var part : parts.values()) RULE.ready(part);
        }
    }

    private static void run(GameTestHelper t, boolean raised) {
        var l = t.getLevel();
        var a = t.absolutePos(new BlockPos(2, 2, 2));
        var b = a.east(4).above(2);
        var c = a.east(6);
        var d = c.south(4).above(2);
        for (var pos : List.of(a, b)) l.setBlockAndUpdate(pos, ROPEWAY_STATION.get().defaultBlockState());
        for (var pos : List.of(a.west(), b.below())) l.setBlockAndUpdate(pos, WORKS_CRATE.get().defaultBlockState());
        var source = (BarrelBlockEntity) l.getBlockEntity(a.west());
        source.setItem(0, new ItemStack(Items.IRON_INGOT, 23));
        var drive = (RopewayStationEntity) l.getBlockEntity(a);
        var other = (RopewayStationEntity) l.getBlockEntity(b);
        if (raised) {
            l.setBlockAndUpdate(a.above(), ROPE_MAST.get().defaultBlockState());
            t.assertTrue(!RULE.complete(new ModuleRule.Source(l, a, l.getBlockState(a), null, a::equals)),
                    "omitted headstock was not quoted");
        }
        t.assertValueEqual(drive.link(l, other), RopewayStationEntity.State.READY, "link before copy");
        drive.advance(l);
        t.assertTrue(drive.cargo().getCount() == 16 && source.getItem(0).getCount() == 7, "real load");
        var loose = new Plan(t, raised ? List.of(a, a.above()) : List.of(a), c);
        t.assertTrue(loose.plannedNote(c).number(0) == 0 &&
                RULE.sockets(loose.planned(c), loose.plannedNote(c)) == (ModuleRule.bit(Direction.SOUTH)
                        | ModuleRule.bit(Direction.NORTH) | ModuleRule.bit(Direction.DOWN)), "external span must be left open");
        var copy = new Plan(t, raised ? List.of(a, b, a.above()) : List.of(a, b), c);
        var rock = c.south(2).above();
        l.setBlockAndUpdate(rock, Blocks.STONE.defaultBlockState());
        t.assertTrue(!RULE.valid(copy.parts.get(c)), "new cable intersects stone");
        l.setBlockAndUpdate(rock, Blocks.AIR.defaultBlockState());
        copy.build(t);
        var third = (RopewayStationEntity) l.getBlockEntity(c);
        var last = (RopewayStationEntity) l.getBlockEntity(d);
        t.assertTrue(third.drive() && third.mate(l) == last && last.mate(l) == third
                && third.face() == Direction.SOUTH && third.cargo().isEmpty() && last.cargo().isEmpty()
                && third.signal() == 0 && drive.mate(l) == other && drive.cargo().getCount() == 16,
                "copy took stock or captured an existing station");

        if (raised) {
            var head = l.getBlockState(c.above());
            var span = third.span();
            t.assertTrue(span != null && span.near() == 1 && span.far() == 0 && span.baseRise() == 2
                    && !l.getBlockState(c).getValue(RopeMastBlock.CROWN) && head.getValue(RopeMastBlock.CROWN)
                    && head.getValue(RopewayStationBlock.FACING) == Direction.SOUTH, "mast lost in rotation");
        }

        var motor = a.south(6).above();
        var bar = motor.east();
        var sign = bar.above();
        var out = motor.east(3).north(2);
        l.setBlockAndUpdate(motor, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, Direction.EAST));
        l.setBlockAndUpdate(bar, CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X));
        l.setBlockAndUpdate(sign, CRANE_STOP.get().defaultBlockState()
                .setValue(CraneStopBlock.AXIS, Direction.Axis.X).setValue(CraneStopBlock.ARRIVAL, true));
        ((BridgeCraneEntity) l.getBlockEntity(motor)).sample(l, new ItemStack(Items.IRON_INGOT, 11));
        ((CraneStopEntity) l.getBlockEntity(sign)).configure(l, new ItemStack(Items.IRON_INGOT, 33));
        l.setBlockAndUpdate(motor.north(), POWER_CABLE.get().defaultBlockState());
        var flight = new Plan(t, List.of(motor, bar, sign), out);
        t.assertTrue(RULE.sockets(l.getBlockState(motor), flight.plannedNote(out))
                == (ModuleRule.bit(Direction.EAST) | ModuleRule.bit(Direction.DOWN) | ModuleRule.bit(Direction.NORTH)),
                "extra feeder faces appeared");
        t.assertTrue(RULE.sockets(l.getBlockState(bar), flight.plannedNote(out.south())) == 0,
                "unused buffer appeared as a cut");
        var shortTrack = new Plan(t, List.of(bar), out);
        t.assertTrue(RULE.sockets(l.getBlockState(bar), shortTrack.plannedNote(out)) == ModuleRule.bit(Direction.WEST),
                "cut track missing");
        var tail = out.south(2);
        l.setBlockAndUpdate(tail, CRANE_RAIL.get().defaultBlockState());
        t.assertTrue(RULE.conflict(flight.parts.get(out.south())) == ModuleRule.bit(Direction.SOUTH),
                "joined an old rail");
        l.setBlockAndUpdate(tail, Blocks.AIR.defaultBlockState());
        flight.build(t);
        var newMotor = (BridgeCraneEntity) l.getBlockEntity(out);
        var plate = (CraneStopEntity) l.getBlockEntity(out.south().above());
        var rail = l.getBlockState(out.south());
        t.assertTrue(plate.item() == Items.IRON_INGOT && plate.goal() == 33
                && !plate.getBlockState().getValue(CraneStopBlock.ARRIVAL)
                && newMotor.direction() == Direction.SOUTH && newMotor.selected() == Items.IRON_INGOT
                && newMotor.batchLimit() == 11 && newMotor.cargo().isEmpty()
                && !rail.getValue(CraneRailBlock.LOW) && rail.getValue(CraneRailBlock.HIGH), "turned request card");
        // A tower landing drawn at a powered floor must not retain that
        // bypass, its travelling parcel, or the source tower's side mask.
        var lift = a.south(2);
        var landing = lift.east();
        l.setBlockAndUpdate(lift, MECHANICAL_LIFT.get().defaultBlockState());
        l.setBlockAndUpdate(landing, LANDING_HEAD.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.EAST).setValue(LandingHeadBlock.KEYED, true));
        var sensor = (TransportBlockEntity) l.getBlockEntity(landing);
        sensor.setFilter(new ItemStack(Items.IRON_INGOT));
        l.setBlockAndUpdate(landing.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        t.assertTrue(l.getBlockState(landing).getValue(LandingHeadBlock.BYPASS), "missing source bypass");
        var tower = a.east(4).south(2);
        var towerCopy = new Plan(t, List.of(lift, landing), tower);
        towerCopy.build(t);
        var receiver = (TransportBlockEntity) l.getBlockEntity(tower.south());
        var turned = receiver.getBlockState();
        t.assertTrue(turned.getValue(LandingHeadBlock.KEYED) && !turned.getValue(LandingHeadBlock.BYPASS)
                && !turned.getValue(TransportBlock.OCCUPIED) && receiver.filterItem() == Items.IRON_INGOT
                && l.getBlockState(tower).getValue(TransportBlock.Lift.LANDINGS) == 4, "live lift ports leaked");
        t.succeed();
    }
}
