package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleRule.Site;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A pair of perfectly fitting plugs can still short two different works.
/// Survey actual pipe-to-pipe contacts only. Machines, pumps and buffers end
/// the survey; neither a common casing nor an idle machine joins two lanes.
/// This runs on a blueprint quote and after placement hooks, never on a tick.
final class LoomBridge {
    private record Lane(BlockPos pos, int id) {}
    private record End(BlockPos pos, Direction side, Lane neighbour) {}
    private record Cell(List<LoomPart> runs, boolean plain) {
        private static final Cell EMPTY = new Cell(List.of(),false);

        static Cell of(BlockState shape, List<LoomPart> parts) {
            var kind = Conduits.raw(shape);
            if (kind == null) return parts.isEmpty() ? EMPTY : new Cell(parts,false);
            int stop = switch (kind) {
                case WATER -> LoomPart.ALL ^ shape.getValue(FluidPipeBlock.JOINT).mask();
                case STEAM -> shape.getValue(SteamDuctBlock.CLOSED) ? LoomPart.ALL : 0;
                case CABLE, SIGNAL -> 0;
            };
            // A conventional straight grows a socket on placement. An
            // absent rendered collar isn't a player-imposed isolation valve.
            return new Cell(List.of(new LoomPart(1,kind,8,8,8,63,stop,63,63,false)),true);
        }

        @Nullable Lane mate(LoomPart p, Direction side, BlockPos at, Cell next) {
            if (next == EMPTY || !p.open(side)) return null;
            var back = side.getOpposite();
            if (next.plain && LoomLinks.entry(runs,p.kind(),side) != p.id()) return null;
            int id = plain ? LoomLinks.entry(next.runs,p.kind(),back) :
                    next.plain ? 1 : LoomLinks.mate(runs,next.runs,p,side);
            var q = Conduits.find(next.runs,id);
            if (q == null || q.kind() != p.kind() || !(p.sends(side) && q.accepts(back)
                    || p.accepts(side) && q.sends(back))) return null;
            return new Lane(at,id);
        }
    }

    private final ServerLevel level;
    private final Map<BlockPos,Cell> plan = new HashMap<>();
    private final Map<BlockPos,Cell> outside = new HashMap<>();
    private final Map<Lane,List<End>> ends = new HashMap<>();
    private final Set<Lane> explored = new HashSet<>();
    private int budget = 1536;

    private LoomBridge(ServerLevel level) { this.level = level; }

    static Map<BlockPos,Integer> conflicts(ServerLevel level, List<Site> sites) {
        if (sites.isEmpty()) return Map.of();
        var check = new LoomBridge(level);
        for (var s : sites) {
            var parts = Conduits.is(s.state()) ? ConduitModules.preview(s.note(), s.rotation()) : List.<LoomPart>of();
            check.plan.put(s.pos(),Cell.of(s.state(),parts));
        }
        for (var e : check.plan.entrySet()) {
            var pos = e.getKey();
            var cell = e.getValue();
            for (var p : cell.runs) for (var side : Conduits.FACES) {
                if (!p.open(side)) continue;
                var next = pos.relative(side);
                if (check.plan.containsKey(next)) continue;
                var mate = cell.mate(p,side,next,check.live(next));
                if (mate != null) check.ends.computeIfAbsent(new Lane(pos,p.id()), k -> new ArrayList<>())
                        .add(new End(pos,side,mate));
            }
        }
        if (check.ends.isEmpty()) return Map.of();
        var bad = new HashMap<BlockPos,Integer>();
        for (var start : check.ends.keySet()) {
            if (check.explored.contains(start)) continue;
            var contacts = check.contacts(start);
            if (contacts.size() < 2 || check.sameService(contacts)) continue;
            for (var e : contacts) bad.merge(e.pos,LoomPart.bit(e.side),(a,b) -> a|b);
        }
        return bad;
    }

    private Cell live(BlockPos at) {
        // Exclude every planned block on the second pass, including sleeves
        // whose new shell has been staged but whose contents are not yet set.
        if (plan.containsKey(at)) return Cell.EMPTY;
        var known = outside.get(at);
        if (known != null) return known;
        var state = PowerCableBlock.loaded(level,at);
        var cell = state == null ? Cell.EMPTY : Cell.of(state,Conduits.is(state)
                ? Conduits.at(level,at) : List.of());
        outside.put(at,cell);
        return cell;
    }

    private List<End> contacts(Lane start) {
        var connected = new ArrayList<End>();
        var work = new ArrayDeque<Lane>();
        work.add(start);
        explored.add(start);
        while (!work.isEmpty()) {
            var lane = work.removeFirst();
            connected.addAll(ends.getOrDefault(lane,List.of()));
            visit(lane,true,work,explored);
        }
        return connected;
    }

    /// One bounded proof per actually bridged component. Most drawings
    /// have no outside through-runs and need no network walk at all. At an
    /// unloaded or very long boundary, require an explicit manual junction.
    private boolean sameService(List<End> contacts) {
        var targets = new HashSet<Lane>();
        for (var end : contacts) targets.add(end.neighbour);
        if (targets.size() == 1) return true;
        var seen = new HashSet<Lane>();
        var work = new ArrayDeque<Lane>();
        var start = contacts.getFirst().neighbour;
        seen.add(start);
        work.add(start);
        while (!work.isEmpty() && budget-- > 0) {
            var lane = work.removeFirst();
            if (targets.remove(lane) && targets.isEmpty()) return true;
            visit(lane,false,work,seen);
        }
        return false;
    }

    private void visit(Lane lane, boolean inside, ArrayDeque<Lane> work, Set<Lane> seen) {
        var cell = inside ? plan.get(lane.pos) : live(lane.pos);
        var p = Conduits.find(cell.runs,lane.id);
        if (p == null) return;
        for (var side : Conduits.FACES) if (p.open(side)) {
            var pos = lane.pos.relative(side);
            var next = inside ? plan.getOrDefault(pos,Cell.EMPTY) : live(pos);
            var mate = cell.mate(p,side,pos,next);
            if (mate != null && seen.add(mate)) work.addLast(mate);
        }
    }
}
