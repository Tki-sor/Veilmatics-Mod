package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// A compact transfer plan. Static railwork is part of the chunk mesh;
/// no rail owns a ticking entity or a second copy of the sample.
final class SampleBank {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH,
            Direction.WEST, Direction.UP, Direction.DOWN};
    private final List<Route> direct;
    private PlantShape.View layout;
    private List<Route> routes;

    record Route(int port, BlockPos endpoint, long path) {
        @Nullable AnalyzerEntity bench(ServerLevel server) {
            if (TransportBlockEntity.present(server, endpoint) instanceof AnalyzerEntity lab
                    && PowerCableBlock.activePosition(server, endpoint)) return lab;
            return null;
        }
    }

    SampleBank(BlockPos pos) {
        var local = new ArrayList<Route>(4);
        for (int i = 0; i < 4; i++) local.add(new Route(i, pos.relative(SIDES[i]), 0));
        direct = List.copyOf(local);
        routes = direct;
    }

    /// A stable breadth-first tree gives each analyzer exactly one path,
    /// even around a loop or with both a rail and a direct carousel socket.
    /// Indices 0..3 always denote the four original ports, in clockwise order.
    List<Route> routes(ServerLevel level, BlockPos root) {
        var view = SampleTrackBlock.BANK.read(level, root);
        if (layout != view) {
            layout = view;
            routes = view.active() ? walk(level, view.parts()) : direct;
        }
        return routes;
    }

    private List<Route> walk(ServerLevel level, List<BlockPos> cells) {
        record Visit(BlockPos pos, int port, long path, int steps) {}
        var list = new ArrayList<>(direct);
        var reached = new HashSet<BlockPos>();
        var rails = new HashSet<>(cells);
        var queue = new ArrayDeque<Visit>();
        for (var socket : direct) {
            var p = socket.endpoint;
            reached.add(p);
            if (rails.remove(p)) queue.add(new Visit(p, socket.port, 1L + SIDES[socket.port].get3DDataValue(), 1));
        }
        while (!queue.isEmpty()) {
            var v = queue.remove();
            for (var side : SIDES) {
                var next = v.pos.relative(side);
                // Do not mark an analyzer "seen" from above or below: it
                // may still have a valid side socket on another branch.
                boolean rail = rails.remove(next);
                if ((!rail && !side.getAxis().isHorizontal()) || !reached.add(next)) continue;
                long code = v.path | (1L + side.get3DDataValue()) << (3 * v.steps);
                if (rail) queue.add(new Visit(next, v.port, code, v.steps + 1));
                else {
                    var state = PowerCableBlock.loaded(level, next);
                    if (state != null && state.getBlock() instanceof IndustrialAnalyzerBlock)
                        list.add(new Route(v.port, next, code));
                }
            }
        }
        return List.copyOf(list);
    }
}
