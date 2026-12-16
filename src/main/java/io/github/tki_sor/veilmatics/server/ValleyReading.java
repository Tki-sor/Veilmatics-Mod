package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ValleyWorks.*;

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
                            Cell second, Bin pickup, Bin branch, Car trolley, Bin store) {
    public enum State {
        OFFLINE, MISSING, READY, WORK, EMPTY, FULL, POWER, DRIVE, STOPPED
    }

    public record Bin(State state, int pieces) {}
    public record Car(State state, float position, int pieces) {}
    public record Dial(State state, int items, int shortfall) {}
    public record Flight(int n, int eighths, boolean waiting) {}

    /// The second nest shares one berth, whether it faces east or west.
    /// Power excludes the common hoist and the cableway. Count no phantom
    /// extra load for a press receiving work from a metered drive motor.
    public record Cell(boolean built, boolean reversed, int watts, List<Flight> belt, int gaps,
                       Dial press, Dial arm, Dial locator, Dial jig) {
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
        return new ValleyReading(world.getGameTime(), bin(world, INPUT, Items.IRON_INGOT), carriage(world),
                bin(world, RECEIVER, Items.IRON_INGOT), mill(world, PRESS, false),
                mill(world, east ? EXTRA.east(11) : PRESS.south(8), east),
                bin(world, CRANE.below(2), trays), bin(world, EXTRA, trays), hoist(world), bin(world, OUTPUT, trays));
    }

    private static Bin bin(ServerLevel world, BlockPos pos, Item item) {
        if (!FreightBay.online(world, pos)) return new Bin(State.OFFLINE, 0);
        if (!WorksCrateBlock.dock(world.getBlockState(pos))) return new Bin(State.MISSING, 0);
        var box = FreightBay.find(world, pos);
        if (box == null) return new Bin(State.STOPPED, 0);
        int pieces = box.countItem(item);
        return new Bin(FreightBay.capacity(box, new ItemStack(item)) <= 0
                ? State.FULL : pieces == 0 ? State.EMPTY : State.READY, pieces);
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
            if (state == null || !(state.getBlock() instanceof TransportBlock) || state.getValue(TransportBlock.FACING) != forward) {
                gaps |= 1 << (i + 6);
            } else if (state.getValue(TransportBlock.OCCUPIED)
                    && TransportBlockEntity.present(world, p) instanceof TransportBlockEntity section) {
                long age = now - section.receivedAt();
                int ticks = Math.max(1, section.travelTicks());
                int offset = Math.clamp(age, 0, ticks) * 8 / ticks;
                flights.add(new Flight(i, offset, section.waitingForOutput(now) && age >= ticks + 4));
            }
        }
        return new Cell(built, reverse, watts, List.copyOf(flights), gaps, drive, hand, die, made);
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
