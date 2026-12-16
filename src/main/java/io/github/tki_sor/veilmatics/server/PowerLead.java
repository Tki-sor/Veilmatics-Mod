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
    private int count;

    public enum End { UNKNOWN, SOCKET, CABLE, OPEN, REVERSED, SOURCE, FORK, LIMIT }

    public int size() {
        return count;
    }

    public BlockPos point(int index) {
        return points[java.util.Objects.checkIndex(index, count)];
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
