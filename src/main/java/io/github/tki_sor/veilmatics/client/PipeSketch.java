package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.PipeTrail.Conflict;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PipeStandBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// Preview only. The placement pass still hits a real, reachable block and
/// waits for the normal server acknowledgement before using it as support.
final class PipeSketch {
    private static final Direction[] SIDES = Direction.values();
    private final BlockState[] states;
    private final Conflict[] faults;
    private Conflict first = Conflict.NONE;
    private int crossings;
    private Quote quote;

    record Quote(long revision, List<BlockPos> path, Set<BlockPos> additions, PipeReserve reserve) {}

    PipeSketch(ClientLevel level, PipeTrail route, List<BlockPos> pins, List<WorkshopPlan.Cell> frozen,
               Quote previous) {
        var cells = route.route().cells();
        states = new BlockState[cells.size()];
        faults = new Conflict[cells.size()];
        var planned = new LinkedHashSet<BlockPos>();
        boolean continuous = !pins.isEmpty() && !route.route().overflow();
        var pinned = new HashSet<>(pins);
        for (var pos : cells) {
            if (!WorkshopPicking.loaded(level, pos)) continue;
            var live = level.getBlockState(pos);
            if (live.canBeReplaced() && !live.hasBlockEntity()) planned.add(pos);
        }
        for (int i = 0; i < cells.size(); ++i) {
            var pos = cells.get(i);
            boolean bridge = !frozen.isEmpty() && frozen.get(i).state().is(ContentRegistry.SADDLE_PIPE.get());
            var live = WorkshopPicking.loaded(level, pos) ? level.getBlockState(pos) : null;
            boolean saddle = live != null && live.getBlock() instanceof SaddlePipeBlock;
            boolean glass = live != null && live.getBlock() instanceof FluidPipeBlock;
            if (saddle) ++crossings;
            if (!saddle && !glass && !planned.contains(pos)) continuous = false;
            var state = glass || saddle ? live : ContentRegistry.FLUID_PIPE.get().defaultBlockState();
            int open = saddle ? 60 : state.getValue(FluidPipeBlock.JOINT).mask();
            var fault = route.check(pos, open, saddle, bridge);
            if (saddle || glass || planned.contains(pos)) {
                var mask = saddle ? SaddlePipeBlock.sockets(live) : glass ? ConnectedPipeModel.ports(live) : 0;
                int projected = connections(level, pos, open, mask, planned);
                for (var side : SIDES) {
                    if (saddle && side.getAxis().isVertical()) continue;
                    state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), (projected & 1 << side.ordinal()) != 0);
                }
                if (fault == Conflict.NONE && !saddle && route.joins(pos, mask, projected, pinned.contains(pos)))
                    fault = Conflict.JOIN;
            }
            states[i] = state;
            faults[i] = fault;
            if (first == Conflict.NONE) first = fault;
        }
        if (continuous && first == Conflict.NONE && !planned.isEmpty()) {
            long revision = SightGlass.plumbingRevision();
            if (previous != null && previous.revision == revision && previous.path.equals(cells)
                    && previous.additions.equals(planned)) quote = previous;
            else quote = new Quote(revision, cells, planned, PipeReserve.measure(planned, (pos, side) -> {
                if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return 0;
                if (!WorkshopPicking.loaded(level, pos)) return -1;
                return FluidPipeBlock.passage(level.getBlockState(pos), side);
            }));
        }
    }

    private static int connections(ClientLevel level, BlockPos pos, int open, int live, Set<BlockPos> planned) {
        int mask = live & open;
        for (Direction side : SIDES) {
            int bit = 1 << side.ordinal();
            if ((open & bit) == 0 || (mask & bit) != 0) continue;
            var other = pos.relative(side);
            if (planned.contains(other) || WorkshopPicking.loaded(level, other)
                    && port(other, level.getBlockState(other), side.getOpposite())) mask |= bit;
        }
        return mask;
    }

    private static boolean port(BlockPos pos, BlockState state, Direction face) {
        if (state.getBlock() instanceof FluidPipeBlock) return state.getValue(FluidPipeBlock.JOINT).passes(face);
        if (state.getBlock() instanceof SaddlePipeBlock) return face.getAxis().isHorizontal();
        if (state.getBlock() instanceof ShuttleValveBlock) return (ShuttleValveBlock.sockets(state) & 1 << face.ordinal()) != 0;
        // Never guess a configurable machine's default face on the client.
        if (!FluidPipeBlock.hasTerminal(state)) return false;
        var ports = FactoryPorts.wiring(pos);
        return ports != null && FluidPipeBlock.terminal(state, face, ports);
    }

    static boolean holds(ItemStack held) {
        return held.is(ContentRegistry.FLUID_PIPE_ITEM.get()) || held.is(ContentRegistry.SADDLE_PIPE_ITEM.get());
    }

    static boolean support(BlockPos pos, BlockState base, Direction face, ItemStack held) {
        if (!holds(held)) return false;
        if (base.getBlock() instanceof PipeStandBlock) return face == base.getValue(PipeStandBlock.FACING);
        if (base.is(ContentRegistry.SERVICE_DECK.get())) return face == Direction.UP;
        return (face.getAxis().isHorizontal() || held.is(ContentRegistry.FLUID_PIPE_ITEM.get())) && port(pos, base, face);
    }

    Conflict conflict() { return first; }
    int crossings() { return crossings; }
    Quote quote() { return quote; }
    BlockState at(int index) { return states[index]; }
    boolean blocked(int index) { return faults[index] != Conflict.NONE; }
}
