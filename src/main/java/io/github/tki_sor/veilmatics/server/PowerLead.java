package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/// Starting at one confirmed machine socket, walk the visible, unambiguous part of
/// the feeder. This is continuity, *not* a power measurement. Never inspect a fuel
/// slot or resolve a neighbouring machine's private settings, even on the server.
public final class PowerLead {
    private static final Direction[] SIDES = Direction.values();
    private final BlockPos[] points = new BlockPos[PowerCableBlock.MAX_LENGTH + 2];
    private final boolean[] lower = new boolean[points.length];
    private int count;

    public enum End { UNKNOWN, SOCKET, CABLE, OPEN, REVERSED, SOURCE, FORK, LIMIT }

    public int size() {
        return count;
    }

    public BlockPos point(int index) {
        return points[java.util.Objects.checkIndex(index, count)];
    }

    public boolean lowerLane(int index) {
        return lower[java.util.Objects.checkIndex(index, count)];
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
            if (!PowerCableBlock.supplyPort(state, side)) continue;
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
        var cursor = new BlockPos.MutableBlockPos();
        while (count < points.length) {
            var at = points[count - 1].relative(heading);
            if (at.getY() > ceiling) return End.UNKNOWN;
            var state = PowerCableBlock.loaded(level, at);
            if (state == null) return End.UNKNOWN;
            for (int i = 0; i < count; i++) {
                if (!points[i].equals(at)) continue;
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
            if (!PowerCableBlock.isConductor(state)) {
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
            Direction next = null;
            for (var side : SIDES) {
                if (side == heading.getOpposite() || !PowerCableBlock.joined(state, side)) continue;
                cursor.setWithOffset(at, side);
                if (cursor.getY() > ceiling) return End.UNKNOWN;
                var neighbour = PowerCableBlock.loaded(level, cursor);
                if (neighbour == null) return End.UNKNOWN;
                if (!PowerCableBlock.isSource(neighbour) && !PowerCableBlock.isConductor(neighbour)) continue;
                if (next != null) return End.FORK;
                next = side;
            }
            if (next == null) return End.CABLE;
            heading = next;
        }
        return End.LIMIT;
    }
}
