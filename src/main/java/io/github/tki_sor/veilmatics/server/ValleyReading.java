package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ValleyWorks.*;

import io.github.tki_sor.veilmatics.simulation.GripperMotion;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/// The gorge's timetable is a read-only view, not a second production model.
/// Only the local owner can ask for it, while the route book is open. Never
/// hand a world, inventory, mutable position, or ItemStack to the GUI thread.
public record ValleyReading(long time, Bin quay, Car rope, Bin landing, Cell first,
                            Cell second, Bin pickup, Bin branch, Car trolley, Bin store, State collector,
                            Approach feed) {
    public enum State {
        OFFLINE, MISSING, READY, WORK, EMPTY, FULL, POWER, DRIVE, STOPPED
    }

    public record Bin(State state, int pieces, int limit) {
        Bin(State state, int pieces) { this(state, pieces, 0); }
    }
    public record Car(State state, float position, int pieces) {}
    public record Dial(State state, int items, int shortfall) {}
    public record Flight(int n, int eighths, boolean waiting) {}

    /// A mirrored line draws from an independent east box. An unrotated
    /// line can take an ordinary local box *or* share the gorge's landing.
    /// Report all seven interconnecting beds, not a guessed split rate.
    public enum Path { EAST, LOCAL, FORK, BACKWARDS, BED, TURN, END }

    public record Approach(Path path, State state, Bin inlet, int cam, int tooth, boolean sideDue,
                           int gaps, List<Flight> belt) {
        public boolean fork() { return cam >= 0; }
        public int broken() { return gaps == 0 ? 0 : Integer.numberOfTrailingZeros(gaps) + 1; }
        public int queued() {
            int n = 0;
            for (var cargo : belt) if (cargo.waiting()) n++;
            return n;
        }
    }

    /// A side elevation of the moving parts in the *flow* direction.
    /// Numerical samples only: no inventory, entity or world references escape this thread.
    public record Movement(int ram, boolean fast, float reach, float height,
                           boolean grasping, float clamps, float stamp) {}

    /// The second nest shares one berth, whether it faces east or west.
    /// Power excludes the common hoist and the cableway. Count no phantom
    /// extra load for a press receiving work from a metered drive motor.
    public record Cell(boolean built, boolean reversed, int watts, List<Flight> belt, int gaps,
                       Dial press, Dial arm, Dial locator, Dial jig, Movement movement) {
        public int missing() {
            return locator.shortfall > 0 ? locator.shortfall : jig.shortfall;
        }

        public State fit() {
            if (jig.state == State.FULL || locator.state == State.FULL) return State.FULL;
            if (jig.state == State.POWER || locator.state == State.POWER) return State.POWER;
            if (jig.state == State.WORK || locator.state == State.WORK) return State.WORK;
            if (jig.state == State.STOPPED || locator.state == State.STOPPED) return State.STOPPED;
            if (jig.state == State.OFFLINE || locator.state == State.OFFLINE) return State.OFFLINE;
            if (jig.state == State.MISSING || locator.state == State.MISSING) return State.MISSING;
            return locator.state == State.READY ? jig.state : locator.state;
        }
    }

    private static final BlockPos EXTRA = CRANE.south(8).below(2);

    public static @Nullable ValleyReading sample(MinecraftServer server, UUID viewer) {
        if (!server.isSameThread() || server.isDedicatedServer() || !ValleySession.active(server)) return null;
        var owner = server.getPlayerList().getPlayer(viewer);
        var world = server.overworld();
        if (owner == null || owner.level() != world || !server.isSingleplayerOwner(owner.nameAndId())) return null;
        var trays = TRANSFER_TRAY_ITEM.get();
        // A rotated copy has its table two cells to the east, not the west.
        boolean east = TransportBlockEntity.present(world, EXTRA.east(2)) instanceof LocatorTableEntity;
        var landing = bin(world, RECEIVER, Items.IRON_INGOT);
        return new ValleyReading(world.getGameTime(), bin(world, INPUT, Items.IRON_INGOT), carriage(world),
                landing, mill(world, PRESS, false),
                mill(world, east ? EXTRA.east(11) : PRESS.south(8), east),
                bin(world, CRANE.below(2), trays), bin(world, EXTRA, trays), hoist(world), bin(world, OUTPUT, trays),
                collector(world, trays), approach(world, east, landing));
    }

    private static Approach approach(ServerLevel level, boolean reversed, Bin landing) {
        var origin = PRESS.west(6);
        var top = origin.above();
        if (reversed || !(TransportBlockEntity.present(level, top) instanceof SpurArmEntity fork)) {
            var inlet = bin(level, reversed ? SECOND_FEED : origin.south(8).west(), Items.IRON_INGOT);
            return new Approach(reversed ? Path.EAST : Path.LOCAL, inlet.state(), inlet, -1, 0, false, 0, List.of());
        }

        int gaps = 0;
        boolean offline = !level.isAreaLoaded(top, 1) || !FreightBay.online(level, origin);
        var cargo = new ArrayList<Flight>(7);
        var head = fork.getBlockState();
        var source = PowerCableBlock.loaded(level, origin);
        var end = PowerCableBlock.loaded(level, origin.south(8));
        for (int i = 1; i <= 7; i++) {
            var at = origin.south(i);
            var belt = PowerCableBlock.loaded(level, at);
            if (belt == null || !FreightBay.online(level, at)) offline = true;
            else if (!SpurArmBlock.goodBed(belt) || TransportBlock.output(belt) != Direction.SOUTH)
                gaps |= 1 << (i - 1);
            else sampleFlight(level, at, i, cargo);
        }
        Path path = !SpurArmBlock.goodBed(source) || TransportBlock.output(source) != Direction.EAST ? Path.BED
                : !SpurArmBlock.sideTo(head, Direction.SOUTH) ? Path.BACKWARDS
                : gaps != 0 ? Path.TURN
                : !SpurArmBlock.goodBed(end) || TransportBlock.output(end) != Direction.EAST ? Path.END : Path.FORK;
        State state = offline || source == null || end == null || !FreightBay.online(level, origin.south(8))
                ? State.OFFLINE : path != Path.FORK ? State.MISSING : SpurArmBlock.bypass(level, top) ? State.STOPPED
                : cargo.size() == 7 && cargo.getFirst().waiting() ? State.FULL
                : cargo.isEmpty() ? State.READY : State.WORK;
        return new Approach(path, state, landing, head.getValue(SpurArmBlock.CAM), fork.teeth(), fork.branchDue(),
                gaps, List.copyOf(cargo));
    }

    private static void sampleFlight(ServerLevel world, BlockPos pos, int n, List<Flight> flights) {
        if (!(TransportBlockEntity.present(world, pos) instanceof TransportBlockEntity section)
                || !section.getBlockState().getValue(TransportBlock.OCCUPIED)) return;
        long now = world.getGameTime();
        long age = now - section.receivedAt();
        int ticks = Math.max(1, section.travelTicks());
        int offset = Math.clamp(age, 0, ticks) * 8 / ticks;
        flights.add(new Flight(n, offset, section.waitingForOutput(now) && age >= ticks + 4));
    }

    private static State collector(ServerLevel world, Item product) {
        var post = EXTRA.above(3);
        if (!FreightBay.online(world, post) || !world.isAreaLoaded(post, 1)) return State.OFFLINE;
        if (!(TransportBlockEntity.present(world, post) instanceof CraneStopEntity stop)
                || !stop.getBlockState().getValue(CraneStopBlock.SOURCE)) return State.MISSING;
        if (world.hasNeighborSignal(post)) return State.STOPPED;
        return stop.item() == null || stop.item() == product ? State.READY : State.EMPTY;
    }

    private static Bin bin(ServerLevel world, BlockPos pos, Item item) {
        if (!FreightBay.online(world, pos)) return new Bin(State.OFFLINE, 0);
        if (!WorksCrateBlock.dock(world.getBlockState(pos))) return new Bin(State.MISSING, 0);
        var box = FreightBay.find(world, pos);
        if (box == null) return new Bin(State.STOPPED, 0);
        int pieces = box.countItem(item);
        return new Bin(FreightBay.capacity(box, new ItemStack(item)) <= 0
                ? State.FULL : pieces == 0 ? State.EMPTY : State.READY, pieces,
                box instanceof WeighPanEntity pan ? pan.limit() : 0);
    }

    private static Car carriage(ServerLevel world) {
        if (!FreightBay.online(world, LOW) || !FreightBay.online(world, HIGH)) return new Car(State.OFFLINE, 0, 0);
        if (!(TransportBlockEntity.present(world, LOW) instanceof RopewayStationEntity left)
                || !(TransportBlockEntity.present(world, HIGH) instanceof RopewayStationEntity right)
                || !left.pairedWith(right)) return new Car(State.MISSING, 0, 0);
        var body = left.drive() ? left : right;
        var span = left.span();
        if (span == null) return new Car(State.MISSING, 0, 0);
        float at = (float) (span.distance(left.location(world.getGameTime(), 0)) / span.run());
        var signal = switch (body.state()) {
            case EMPTY -> State.EMPTY;
            case POWER -> State.POWER;
            case MOVING -> State.WORK;
            case BRAKED -> State.STOPPED;
            case FULL -> State.FULL;
            case ASLEEP -> State.OFFLINE;
            case BROKEN, NO_BAY, BLOCKED, OPEN, MAST -> State.MISSING;
            default -> State.READY;
        };
        return new Car(signal, at, left.cargo().getCount());
    }

    private static Car hoist(ServerLevel world) {
        if (!FreightBay.online(world, CRANE)) return new Car(State.OFFLINE, 0, 0);
        if (!(TransportBlockEntity.present(world, CRANE) instanceof BridgeCraneEntity crane)
                || crane.direction() != Direction.SOUTH) return new Car(State.MISSING, 0, 0);
        long elapsed = world.getGameTime() - crane.started();
        float along = crane.travel().reach((float) elapsed / OverheadTravel.PERIOD);
        var signal = switch (crane.status()) {
            case FULL, STOCKED, WHOLE_LOT -> State.FULL;
            case STOPPED, STATION_HELD -> State.STOPPED;
            case WAIT_POWER -> State.POWER;
            case MOVING -> State.WORK;
            case OFFLINE -> State.OFFLINE;
            case EMPTY -> State.EMPTY;
            case READY -> State.READY;
            default -> State.MISSING;
        };
        return new Car(signal, Math.clamp(along / 11, 0f, 1f), crane.cargo().getCount());
    }

    private static Cell mill(ServerLevel world, BlockPos press, boolean reverse) {
        var forward = reverse ? Direction.WEST : Direction.EAST;
        var motor = press.relative(reverse ? Direction.NORTH : Direction.SOUTH, 3);
        var arm = press.relative(forward, 8);
        var bed = arm.relative(forward);
        var jig = bed.relative(forward);
        boolean built = unit(world, press, MECHANICAL_PRESS.get()) || unit(world, bed, LOCATOR_TABLE.get());
        var drive = dial(world, press, MECHANICAL_PRESS.get(), IRON_PLATE.get());
        var hand = dial(world, arm, PICKER_ARM.get(), null);
        var die = dial(world, bed, LOCATOR_TABLE.get(), null);
        var made = dial(world, jig, JIG_TABLE.get(), TRANSFER_TRAY_ITEM.get());
        int watts = power(world, motor, ELECTRIC_MOTOR.get())
                + power(world, arm, PICKER_ARM.get()) + power(world, bed, LOCATOR_TABLE.get())
                + power(world, jig, JIG_TABLE.get());
        var flights = new ArrayList<Flight>();
        int gaps = 0;
        long now = world.getGameTime();
        for (int i = -6; i <= 7; i++) if (i != 0) {
            var p = press.relative(forward, i);
            var state = PowerCableBlock.loaded(world, p);
            if (state == null || !(state.getBlock() instanceof TransportBlock) || TransportBlock.output(state) != forward) {
                gaps |= 1 << (i + 6);
            } else if (state.getValue(TransportBlock.OCCUPIED)) sampleFlight(world, p, i, flights);
        }
        var motion = movement(world, now, press, arm, bed, jig, reverse);
        return new Cell(built, reverse, watts, List.copyOf(flights), gaps, drive, hand, die, made, motion);
    }

    private static Movement movement(ServerLevel world, long now, BlockPos press, BlockPos arm,
                                     BlockPos bed, BlockPos jig, boolean reverse) {
        var state = PowerCableBlock.loaded(world, press);
        boolean mounted = state != null && state.is(MECHANICAL_PRESS.get());
        int ram = mounted ? state.getValue(MechanicalPressBlock.PROGRESS) : 0;
        boolean fast = mounted && state.getValue(MechanicalPressBlock.UPGRADED);
        float reach = -5, height = 11;
        boolean held = false;
        if (TransportBlockEntity.present(world, arm) instanceof PickerArmEntity picker) {
            // carrying() is a client-side display stack only. The server's comparator
            // distinguishes a genuine load from the one-step "sent" acknowledgement.
            held = picker.output() == 8;
            if (picker.movedAt() >= 0 || held) {
                var a = picker.from();
                var b = picker.to();
                float elapsed = (float)(now - picker.movedAt()) / picker.travelTicks();
                float face = 180 - picker.getBlockState().getValue(PickerArmBlock.FACING).toYRot();
                var pose = GripperMotion.stroke(a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), face,
                        elapsed, held, picker.trimming());
                reach = (float)Math.sin(Math.toRadians(pose.yaw())) * pose.reach() * (reverse ? -1 : 1);
                height = pose.height();
            }
        }
        float clamps = TransportBlockEntity.present(world, bed) instanceof LocatorTableEntity locator
                ? locator.closure(now, 0) : 0;
        float stamp = TransportBlockEntity.present(world, jig) instanceof JigTableEntity die
                ? die.carriage(now, 0) : 0;
        return new Movement(ram, fast, reach, height, held, clamps, stamp);
    }

    private static boolean unit(ServerLevel level, BlockPos p, Block block) {
        var state = PowerCableBlock.loaded(level, p);
        return state != null && state.is(block);
    }

    private static int power(ServerLevel level, BlockPos p, Block block) {
        return unit(level, p, block) ? Math.max(0, PowerCircuit.actualW(level, p)) : 0;
    }

    private static Dial dial(ServerLevel world, BlockPos p, Block block, @Nullable Item expected) {
        var state = PowerCableBlock.loaded(world, p);
        if (state == null) return new Dial(State.OFFLINE, 0, 0);
        if (!state.is(block)) return new Dial(State.MISSING, 0, 0);
        var m = ModuleBench.read(world, p);
        var flag = switch (m.stop()) {
            case MATERIAL -> State.EMPTY;
            case OUTPUT -> State.FULL;
            case POWER -> State.POWER;
            case AXLE -> State.DRIVE;
            case PAUSED -> State.STOPPED;
            case RUNNING, CALIBRATING -> State.WORK;
            default -> State.READY;
        };
        int delivered = expected != null && Item.getId(expected) == m.itemId() ? m.items() : 0;
        return new Dial(flag, delivered, m.supply());
    }
}
