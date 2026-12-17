package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.Conduits.*;

/// A drag is one continuous run, not independent per-cell guesses. Try the
/// requested cross section over the entire polyline, including its risers.
/// A survey never moves any existing part or allocates a real identity.
final class LoomRoute {
    private LoomRoute() {}
    private static final int[] STOP = {8,3,13};
    private record Cell(BlockPos pos, BlockState state, List<LoomPart> before, int mask) {}
    private record Placement(BlockPos pos, BlockState before, BlockState after,
                             List<LoomPart> old, List<LoomPart> next) {}
    private record Run(int score, List<LoomPart> picked) {}

    private static Direction direction(BlockPos a, BlockPos b) {
        for (var d : FACES) if (a.relative(d).equals(b)) return d;
        return null;
    }

    static List<LoomPart> plot(net.minecraft.world.level.Level level, List<BlockPos> path,
                               Kind kind, Direction along, int snap) {
        if (path.isEmpty() || path.size() > 128 || kind == null || along == null || snap < -1 || snap >= 9)
            return List.of();
        var seen = new HashSet<BlockPos>();
        var cells = new ArrayList<Cell>(path.size());
        Direction forward = path.size() < 2 ? along : direction(path.getFirst(),path.get(1));
        if (forward == null) return List.of();
        var first = forward.getAxis();
        int axes = 0;
        for (int i = 0; i < path.size(); i++) {
            var pos = path.get(i);
            if (!seen.add(pos)) return List.of();
            var state = PowerCableBlock.loaded(level,pos);
            if (state == null || !site(level,pos,state)) return List.of();
            var back = forward.getOpposite();
            if (i + 1 < path.size()) forward = direction(pos,path.get(i + 1));
            if (forward == null) return List.of();
            axes |= 1 << forward.getAxis().ordinal();
            int mask = LoomPart.bit(back) | LoomPart.bit(forward);
            cells.add(new Cell(pos,state,preview(level,pos),mask));
        }
        Run best = null;
        var world = new HashMap<BlockPos,List<LoomPart>>();
        for (var c : cells) world.put(c.pos,c.before);
        for (int y : STOP) for (int x : STOP) for (int z : STOP) {
            var test = new LoomPart(0,kind,x,y,z,1,0,63,63,snap != -1);
            if (snap != -1 && index(test,first) != snap) continue;
            if (Integer.bitCount(axes) == 1 && test.offset(first) != 8) continue;
            var candidate = tryRun(level,world,cells,test,best == null ? Integer.MAX_VALUE : best.score);
            if (candidate != null && (best == null || candidate.score < best.score)) best = candidate;
            if (best != null && best.score == 0) return best.picked;
        }
        return best == null ? List.of() : best.picked;
    }

    private static int index(LoomPart p, Direction.Axis axis) {
        int column = axis == Direction.Axis.X ? p.z() : p.x();
        int row = axis == Direction.Axis.Y ? p.z() : p.y();
        return (column - 3) / 5 + (row - 3) / 5 * 3;
    }

    private static boolean same(LoomPart a, LoomPart b, Direction.Axis along) {
        return (along == Direction.Axis.X || a.x() == b.x())
                && (along == Direction.Axis.Y || a.y() == b.y())
                && (along == Direction.Axis.Z || a.z() == b.z());
    }

    private static LoomPart reuse(Cell cell, LoomPart candidate, boolean endpoint) {
        for (var p : cell.before) {
            if (p.kind() != candidate.kind()) continue;
            boolean hit = false;
            for (var face : FACES) {
                if ((candidate.sides() & p.sides() & LoomPart.bit(face)) != 0
                        && same(p,candidate,face.getAxis())) hit = true;
            }
            if (!hit && (!endpoint || p.x()!=candidate.x() || p.y()!=candidate.y() || p.z()!=candidate.z())) continue;
            if ((candidate.sides() & p.blocked()) != 0) return null;
            if ((candidate.sides() & ~p.sides()) == 0) return p;
            if (p.fixed() || !endpoint) return null;
            return p.withSides(p.sides() | candidate.sides());
        }
        return candidate;
    }

    private static Run tryRun(net.minecraft.world.level.Level level, Map<BlockPos,List<LoomPart>> world,
                              List<Cell> cells, LoomPart template, int maximum) {
        int cost = Math.abs(template.x()-8) + Math.abs(template.y()-8) + Math.abs(template.z()-8);
        if (cost >= maximum) return null;
        var surveyed = new HashMap<BlockPos,List<LoomPart>>();
        var selected = new ArrayList<LoomPart>(cells.size());
        boolean changed = false;
        for (int i = 0; i < cells.size(); i++) {
            var cell = cells.get(i);
            var p = reuse(cell,template.withSides(cell.mask),i == 0 || i + 1 == cells.size());
            if (p == null) return null;
            changed |= p.id() == 0 || !cell.before.contains(p);
            if (p.id() == 0) cost += 32;
            if (cost >= maximum) return null;
            var result = p.id() > 0 && cell.before.contains(p) ? cell.before : keyed(substitute(cell.before,p.id(),p));
            if (!fits(result,cell.state,null)) return null;
            surveyed.put(cell.pos,result);
            selected.add(p);
        }
        // Repeating an entire drag in automatic mode adds another straight
        // run rather than accepting a zero-material operation. A precise
        // selection, or an extension with shared endpoints, still reuses it.
        if (!changed && !template.fixed()) return null;
        Function<BlockPos,List<LoomPart>> previous = p -> world.computeIfAbsent(p,q -> preview(level,q));
        Function<BlockPos,List<LoomPart>> current = p -> surveyed.containsKey(p) ? surveyed.get(p) : previous.apply(p);
        for (int i = 0; i < cells.size(); i++) {
            var c = cells.get(i);
            var here = surveyed.get(c.pos);
            var p = selected.get(i);
            if (p.id() == 0) p = here.getLast();
            if (!neighborhood(level,c.pos,previous,current)) return null;
            for (var d : FACES) {
                if (!p.open(d)) continue;
                var next = c.pos.relative(d);
                var there = current.apply(next);
                var mate = find(there,LoomLinks.mate(here,there,p,d));
                if ((i > 0 && next.equals(cells.get(i-1).pos))
                        || (i+1 < cells.size() && next.equals(cells.get(i+1).pos))) {
                    if (mate == null || !same(p,mate,d.getAxis())) return null;
                } else {
                    if (mate != null && !same(p,mate,d.getAxis())) cost += 320;
                    if (mate == null && LoomLinks.entry(there,p.kind(),d.getOpposite()) > 0) cost += 640;
                }
            }
        }
        return cost >= maximum ? null : new Run(cost,List.copyOf(selected));
    }

    /// Check both sides of a boundary. In particular creating a straighter
    /// contact may not silently steal an active offset channel from a peer.
    static boolean neighborhood(net.minecraft.world.level.Level level, BlockPos pos,
                                        Function<BlockPos,List<LoomPart>> before,
                                        Function<BlockPos,List<LoomPart>> after) {
        var state = PowerCableBlock.loaded(level,pos);
        if (state == null || !fits(after.apply(pos),state,
                d -> after.apply(pos.relative(d)))) return false;
        for (var d : FACES) {
            var next = pos.relative(d);
            var old = before.apply(pos);
            var was = before.apply(next);
            var now = after.apply(pos);
            var peer = after.apply(next);
            if (!peer.isEmpty()) {
                var block = PowerCableBlock.loaded(level,next);
                if (block == null || !fits(peer,block,
                        s -> after.apply(next.relative(s)))) return false;
            }
            for (var p : old) {
                if (!p.open(d)) continue;
                var change = find(now,p.id());
                if (change == null || !change.open(d)) continue;
                if (was.isEmpty()) {
                    if (!peer.isEmpty() || old == now || now.size() <= old.size()) continue;
                    var adjacent = PowerCableBlock.loaded(level,next);
                    if (adjacent == null) return false;
                    if (adjacent.isAir()) continue;
                    int current = LoomContact.role(level,pos,old,p,d,adjacent);
                    if (current != 0 && LoomContact.role(level,pos,now,change,d,adjacent) != current) return false;
                    continue;
                }
                int prior = LoomLinks.mate(old,was,p,d);
                if (prior > 0 && prior != LoomLinks.mate(now,peer,change,d)) return false;
            }
        }
        return true;
    }

    static boolean valid(net.minecraft.world.level.Level level, BlockPos pos, int id, @Nullable LoomPart replacement) {
        var state = PowerCableBlock.loaded(level,pos);
        if (state == null || !site(level,pos,state)) return false;
        var list = preview(level,pos);
        if (id == -1) return replacement == null && !list.isEmpty();
        var original = find(list,id);
        if (original == null || id < 1) return false;
        if (replacement != null && (replacement.id() != id || replacement.kind() != original.kind()
                || !replacement.valid())) return false;
        var next = substitute(list,id,replacement);
        return neighborhood(level,pos,q -> preview(level,q),q -> q.equals(pos) ? next : preview(level,q));
    }

    private static int obtain(ServerPlayer player, Kind kind, int count, boolean take) {
        if (player.hasInfiniteMaterials()) return 0;
        var inv = player.getInventory();
        for (int i = 0; i <= Inventory.INVENTORY_SIZE && count > 0; i++) {
            int slot = i == Inventory.INVENTORY_SIZE ? Inventory.SLOT_OFFHAND : i;
            var stack = inv.getItem(slot);
            if (!stack.is(kind.item()) || !stack.isComponentsPatchEmpty()) continue;
            int n = Math.min(count,stack.getCount());
            if (take) stack.shrink(n);
            count -= n;
        }
        if (take) inv.setChanged();
        return count;
    }

    static boolean lay(ServerPlayer player, List<BlockPos> path, Kind kind, Direction along, int snap) {
        ServerLevel level = player.level();
        if (kind == null || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || !player.isHolding(kind.item()) || path.isEmpty() || path.size() > 128) return false;
        var datum = new ModuleDatum(player);
        var hand = kind.item().getDefaultInstance();
        for (var p : path)
            if (!ModuleDrawing.accessible(player,p) || !datum.reaches(p) || !player.mayUseItemAt(p,Direction.UP,hand))
                return false;
        var run = plot(level,path,kind,along,snap);
        if (run.isEmpty()) return false;
        int cost = 0;
        for (var part : run) if (part.id() == 0) cost++;
        if (obtain(player,kind,cost,false) != 0) return false;
        if (level.captureBlockSnapshots || level.restoringBlockSnapshots || !level.getServer().isSameThread())
            return false;
        var changes = new ArrayList<Placement>();
        for (int i = 0; i < path.size(); i++) {
            var pos = path.get(i);
            var line = run.get(i);
            var row = preview(level,pos);
            if (line.id() > 0 && row.contains(line)) continue;
            var existing = level.getBlockState(pos);
            var host = shell(existing,false,deck(existing),ConduitBlock.tread(existing));
            changes.add(new Placement(pos,existing,host,row,substitute(row,line.id(),line)));
        }
        var costs = new int[Kind.values().length];
        costs[kind.ordinal()] = cost;
        return install(player,path,kind,changes,costs,null,null);
    }

    static boolean pull(ServerPlayer player, List<BlockPos> path, Kind kind, long stamp) {
        var level = player.level();
        if (kind == null || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || !player.getMainHandItem().is(kind.item()) || !LoomHarness.equipped(player)
                || !LoomOrder.continuous(path) || level.captureBlockSnapshots || level.restoringBlockSnapshots
                || !level.getServer().isSameThread()) return false;
        var datum = new ModuleDatum(player);
        for (var p : path) if (!datum.permitted(p)) return false;
        var plan = LoomHarness.quote(level,path,kind,RackGauge.read(player.getOffhandItem()));
        if (plan == null || plan.stamp() != stamp || plan.clash() >= 0) return false;
        var changes = new ArrayList<Placement>();
        var costs = new int[Kind.values().length];
        var anchors = new HashMap<BlockPos,List<LoomPart>>();
        for (int i = 0; i < path.size(); ++i) {
            var pos = path.get(i);
            var next = plan.layouts().get(i);
            var row = preview(level,pos);
            if (row.equals(next)) {
                anchors.put(pos,row);
                continue;
            }
            for (var line : next) if (line.id() == 0) {
                if (!player.mayUseItemAt(pos,Direction.UP,line.kind().item().getDefaultInstance())) return false;
                ++costs[line.kind().ordinal()];
            }
            var existing = level.getBlockState(pos);
            var host = shell(existing,false,deck(existing),ConduitBlock.tread(existing));
            changes.add(new Placement(pos,existing,host,row,next));
        }
        if (!pay(player,costs,false)) return false;
        return install(player,path,kind,changes,costs,anchors,plan.gauge());
    }

    private static boolean pay(ServerPlayer player, int[] costs, boolean take) {
        for (var kind : Kind.values()) {
            int n = costs[kind.ordinal()];
            if (n > 0 && obtain(player,kind,n,take) != 0) return false;
        }
        return true;
    }

    private static boolean install(ServerPlayer player, List<BlockPos> path, Kind kind,
                                   List<Placement> changes, int[] costs,
                                   @Nullable Map<BlockPos,List<LoomPart>> anchors, @Nullable RackGauge gauge) {
        if (changes.isEmpty()) return false;
        var level = player.level();
        var hand = kind.item().getDefaultInstance();
        var shells = new ArrayList<BlockSnapshot>();
        var events = new ArrayList<BlockSnapshot>();
        boolean paid = false;
        try {
            for (var change : changes) {
                if (change.after == change.before) {
                    // Extra lanes inside an occupied box still need the same
                    // protection decision as placing a new shell.
                    events.add(BlockSnapshot.create(level.dimension(),level,change.pos));
                } else {
                    if (!ModuleStage.write(level,shells,change.pos,change.after)) return false;
                    events.add(shells.getLast());
                }
            }
            if (events.size() == 1 ? EventHooks.onBlockPlace(player,events.getFirst(),Direction.UP)
                    : EventHooks.onMultiBlockPlace(player,List.copyOf(events),Direction.UP)) return false;
            if (!player.isAlive() || player.isSpectator() || !player.mayBuild() || player.level() != level
                    || !player.isHolding(kind.item()) || !pay(player,costs,false)) return false;
            var check = new ModuleDatum(player);
            if (anchors != null) {
                if (!LoomHarness.equipped(player) || !player.getMainHandItem().is(kind.item())
                        || !java.util.Objects.equals(gauge,RackGauge.read(player.getOffhandItem()))) return false;
                for (var entry : anchors.entrySet())
                    if (!check.permitted(entry.getKey()) || !preview(level,entry.getKey()).equals(entry.getValue())) return false;
            }
            for (var change : changes) {
                if (PowerCableBlock.loaded(level,change.pos) != change.after || !check.permitted(change.pos)
                        || !player.mayUseItemAt(change.pos,Direction.UP,hand)) return false;
                if (anchors != null) for (var line : change.next)
                    if (line.id() == 0 && !player.mayUseItemAt(change.pos,Direction.UP,
                            line.kind().item().getDefaultInstance())) return false;
                var tray = get(level,change.pos);
                if (tray == null || !(is(change.before) ? tray.parts().equals(change.old) : tray.parts().isEmpty()))
                    return false;
            }
            // No trip through a live network or observer before the last
            // shell and all hooks succeeded. stage() has no side effects.
            pay(player,costs,true);
            paid = true;
            for (var change : changes) get(level,change.pos).stage(change.next);
        } finally {
            if (!paid && !shells.isEmpty()) {
                level.restoringBlockSnapshots = true;
                try {
                    for (var prior : shells.reversed()) ModuleStage.restore(level,prior);
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }
        for (var prior : shells) {
            var pos = prior.getPos();
            level.getBlockState(pos).onPlace(level,pos,prior.getState(),false);
        }
        for (var change : changes) {
            var tray = get(level,change.pos);
            if (tray != null) tray.invalidate();
        }
        for (var prior : shells) {
            var pos = prior.getPos();
            level.markAndNotifyBlock(pos,level.getChunkAt(pos),prior.getState(),level.getBlockState(pos),
                    Block.UPDATE_ALL,Block.UPDATE_LIMIT);
        }
        level.playSound(null,path.getFirst(),SoundEvents.IRON_TRAPDOOR_CLOSE,SoundSource.BLOCKS,.62f,1.2f);
        level.gameEvent(player,GameEvent.BLOCK_PLACE,path.getFirst());
        player.containerMenu.broadcastChanges();
        return true;
    }
}
