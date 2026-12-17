package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/// Starting at one confirmed machine socket, walk the visible, unambiguous part of
/// the feeder. This is continuity, *not* a power measurement. Never inspect a fuel
/// slot or resolve a neighbouring machine's private settings, even on the server.
public final class PowerLead {
    private static final Direction[] SIDES = Direction.values();
    private final BlockPos[] points = new BlockPos[PowerCableBlock.MAX_LENGTH + 2];
    private final boolean[] lower = new boolean[points.length];
    private final int[] lanes = new int[points.length];
    private int count;

    public enum End { UNKNOWN, SOCKET, CABLE, OPEN, REVERSED, PORT_CLOSED, PORT_REVERSED, SOURCE, FORK, LIMIT }

    public int size() {
        return count;
    }

    public BlockPos point(int index) {
        return points[java.util.Objects.checkIndex(index, count)];
    }

    public int channel(int index) {
        return lanes[java.util.Objects.checkIndex(index, count)];
    }

    public boolean lowerLane(int index) {
        return lower[java.util.Objects.checkIndex(index, count)];
    }

    /// A generator may face away from a dead lead, and a cabinet can carry
    /// two different sockets on one face. Read the same seats as the model,
    /// not the private port settings or a guessed default orientation.
    private static int contact(Level level, BlockPos at, Direction side, BlockState machine, boolean inlet) {
        var lines = Conduits.get(level, at);
        if (lines == null) return -1;
        var parts = lines.parts();
        if (PowerCableBlock.isConductor(machine))
            return LoomLinks.entry(parts, LoomPart.Kind.CABLE, side);
        if (level.isClientSide()) {
            for (int i = 0; i < parts.size(); i++) {
                var line = parts.get(i);
                if (line.kind() == LoomPart.Kind.CABLE && lines.socket(i, side) == (inlet ? 1 : 2))
                    return line.id();
            }
            return -1;
        }
        var target = at.relative(side);
        boolean paired = PowerCableBlock.paired(level, target, machine, side.getOpposite());
        if (!paired && !inlet && !PowerCableBlock.supplyPort(level, target, machine, side)) return -1;
        return LoomLinks.terminal(parts, side, paired, inlet);
    }

    /// Stations with no assigned socket accept all six faces. A second lead
    /// means we cannot tell which one should have carried the missing power.
    public End traceAny(Level level, BlockPos load, int ceiling) {
        count = 0;
        if (load.getY() > ceiling || PowerCableBlock.loaded(level, load) == null) return End.UNKNOWN;
        points[count++] = load.immutable();
        Direction socket = null;
        var cursor = new BlockPos.MutableBlockPos();
        for (var side : SIDES) {
            cursor.setWithOffset(load, side);
            if (cursor.getY() > ceiling) return End.UNKNOWN;
            var state = PowerCableBlock.loaded(level, cursor);
            if (state == null) return End.UNKNOWN;
            if (Conduits.is(state) ? !PowerCableBlock.supplyPort(level, cursor, state, side)
                    : !PowerCableBlock.supplyPort(state, side)) continue;
            if (socket != null) return End.FORK;
            socket = side;
        }
        return socket != null ? trace(level, load, socket, ceiling) : End.SOCKET;
    }

    /// Follow a single line in either a client scene or a native server fixture.
    /// A branch without a paid edge has no knowable upstream direction: stop at the tee.
    public End trace(Level level, BlockPos load, Direction socket, int ceiling) {
        count = 0;
        if (load.getY() > ceiling) return End.UNKNOWN;
        var terminal = PowerCableBlock.loaded(level, load);
        if (terminal == null) return End.UNKNOWN;
        points[count++] = load.immutable();
        Direction heading = socket;
        int expected = 0;
        var cursor = new BlockPos.MutableBlockPos();
        while (count < points.length) {
            var at = points[count - 1].relative(heading);
            if (at.getY() > ceiling) return End.UNKNOWN;
            var state = PowerCableBlock.loaded(level, at);
            if (state == null) return End.UNKNOWN;
            LoomPart cable = null;
            if (Conduits.is(state)) {
                int id = expected > 0 ? expected : count == 1
                        ? contact(level, at, heading.getOpposite(), terminal, true)
                        : LoomLinks.entry(Conduits.at(level, at), LoomPart.Kind.CABLE, heading.getOpposite());
                if (id < 1) return count == 1 ? End.SOCKET : End.CABLE;
                cable = Conduits.find(level, at, id);
                if (cable == null) return End.UNKNOWN;
                if (!LoomLinks.sends(cable, heading.getOpposite())) {
                    lanes[count] = cable.id();
                    lower[count] = false;
                    points[count++] = at;
                    return End.PORT_REVERSED;
                }
            }
            expected = 0;
            lanes[count] = cable == null ? 0 : cable.id();
            for (int i = 0; i < count; i++) {
                if (!points[i].equals(at) || lanes[i] != lanes[count]) continue;
                if (i == 0 || !(state.getBlock() instanceof WireBridgeBlock)
                        || at.get(heading.getAxis()) != points[i - 1].get(heading.getAxis())) return End.UNKNOWN;
            }
            if (PowerCableBlock.isSource(state) || count == 1
                    && state.getBlock() instanceof FlywheelStarterBlock
                    && state.getValue(FlywheelStarterBlock.FACING) == heading.getOpposite()
                    && terminal.getBlock() instanceof ElectricMotorBlock) {
                lower[count] = false;
                points[count++] = at;
                return End.SOURCE;
            }
            boolean gate = PowerDisconnectBlock.gate(state);
            boolean governor = state.getBlock() instanceof FeederGovernorBlock;
            if (cable == null && !PowerCableBlock.isConductor(state)) {
                if (count > 1) return End.CABLE;
                return End.SOCKET;
            }
            if (count > PowerCableBlock.MAX_LENGTH) return End.LIMIT;
            boolean bridge = state.getBlock() instanceof WireBridgeBlock;
            if ((gate || governor) && !PowerDisconnectBlock.port(state, heading)
                    || bridge && !WireBridgeBlock.allows(state, heading))
                return count == 1 ? End.SOCKET : End.CABLE;
            lower[count] = bridge && WireBridgeBlock.lower(state, heading);
            points[count++] = at;
            if (governor || bridge) continue;
            if (state.getBlock() instanceof SupplyYokeBlock) {
                if (state.getValue(SupplyYokeBlock.FACING) != heading.getOpposite()) return End.REVERSED;
                if (!state.getValue(SupplyYokeBlock.LOCK)) return End.FORK;
                heading = SupplyYokeBlock.inlet(state, false);
                continue;
            }
            if (gate) {
                if (state.getValue(PowerDisconnectBlock.OPEN)) return End.OPEN;
                if (!PowerDisconnectBlock.allowsSearch(state, heading)) return End.REVERSED;
                continue;
            }
            // There is only one possible upstream arm on a two-ended run.
            // On a tee, a closed spare outlet is not evidence of a supply fault.
            if (cable != null) {
                int upstream = cable.sides() & ~LoomPart.bit(heading.getOpposite());
                if (Integer.bitCount(upstream) == 1) {
                    if ((cable.blocked() & upstream) != 0) return End.PORT_CLOSED;
                    if ((cable.input() & upstream) == 0) return End.PORT_REVERSED;
                }
            }
            Direction next = null;
            for (var side : SIDES) {
                if (side == heading.getOpposite()) continue;
                if (cable == null ? !PowerCableBlock.joined(state, side) : !LoomLinks.receives(cable, side)) continue;
                cursor.setWithOffset(at, side);
                if (cursor.getY() > ceiling) return End.UNKNOWN;
                var neighbour = PowerCableBlock.loaded(level, cursor);
                if (neighbour == null) return End.UNKNOWN;
                int id = 0;
                if (Conduits.is(neighbour)) {
                    var peers = Conduits.at(level, cursor);
                    id = cable == null ? LoomLinks.entry(peers, LoomPart.Kind.CABLE, side.getOpposite())
                            : LoomLinks.mate(Conduits.at(level, at), peers, cable, side);
                    if (id < 1) continue;
                    var candidate = Conduits.find(peers, id);
                    if (candidate == null) continue;
                    // A single physical continuation may end at a reversed socket.
                    // Follow it for the clamp, never for energy settlement.
                    if (!LoomLinks.sends(candidate, side.getOpposite()) && (cable == null ||
                            Integer.bitCount(cable.sides() & ~LoomPart.bit(heading.getOpposite())) != 1)) continue;
                } else {
                    if (!PowerCableBlock.isSource(neighbour) && !PowerCableBlock.isConductor(neighbour)) continue;
                    if (cable != null && contact(level, at, side, neighbour, false) != cable.id()) continue;
                }
                if (next != null) return End.FORK;
                expected = id;
                next = side;
            }
            if (next == null) return End.CABLE;
            heading = next;
        }
        return End.LIMIT;
    }
}
