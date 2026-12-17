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
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.Conduits.*;

/// A drag is one continuous run, not independent per-cell guesses. Try the
/// requested cross section over the entire polyline, including its risers.
/// A survey never moves any existing part or allocates a real identity.
final class LoomRoute {
    private LoomRoute() {}
    private static final int[] STOP = {8,3,13};
    private record Cell(BlockPos pos, BlockState state, List<LoomPart> before, int mask) {}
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
        for (int i = 0; i < cells.size(); i++) {
            var cell = cells.get(i);
            var p = reuse(cell,template.withSides(cell.mask),i == 0 || i + 1 == cells.size());
            if (p == null) return null;
            if (p.id() == 0) cost += 32;
            if (cost >= maximum) return null;
            var result = keyed(substitute(cell.before,p.id(),p));
            if (!fits(result,deck(cell.state),BeltLoom.supports(cell.state))) return null;
            surveyed.put(cell.pos,result);
            selected.add(p);
        }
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
                if (surveyed.containsKey(next)) {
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
    private static boolean neighborhood(net.minecraft.world.level.Level level, BlockPos pos,
                                        Function<BlockPos,List<LoomPart>> before,
                                        Function<BlockPos,List<LoomPart>> after) {
        var state = PowerCableBlock.loaded(level,pos);
        if (state == null || !fits(after.apply(pos),deck(state),BeltLoom.supports(state),
                d -> after.apply(pos.relative(d)))) return false;
        for (var d : FACES) {
            var next = pos.relative(d);
            var old = before.apply(pos);
            var was = before.apply(next);
            var now = after.apply(pos);
            var peer = after.apply(next);
            if (!peer.isEmpty()) {
                var block = PowerCableBlock.loaded(level,next);
                if (block == null || !fits(peer,deck(block),BeltLoom.supports(block),
                        s -> after.apply(next.relative(s)))) return false;
            }
            for (var p : old) {
                if (!p.open(d)) continue;
                var change = find(now,p.id());
                if (change == null || !change.open(d)) continue;
                if (was.isEmpty()) {
                    if (peer.isEmpty() && LoomLinks.entry(old,p.kind(),d) == p.id()
                            && LoomLinks.entry(now,p.kind(),d) != p.id()) return false;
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
        var before = new ArrayList<Cell>(path.size());
        for (var pos : path) before.add(new Cell(pos,level.getBlockState(pos),preview(level,pos),0));
        for (int i = 0; i < run.size(); i++) {
            var c = before.get(i);
            var p = run.get(i);
            if (p.id() > 0 && c.before.contains(p)) continue;
            if (!set(level,c.pos,substitute(c.before,p.id(),p),deck(c.state))) {
                for (int j = i; j >= 0; j--) {
                    var old = before.get(j);
                    if (is(old.state) || BeltLoom.supports(old.state)) set(level,old.pos,old.before,deck(old.state));
                    else level.setBlock(old.pos,old.state,Block.UPDATE_ALL | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
                }
                return false;
            }
        }
        obtain(player,kind,cost,true);
        level.playSound(null,path.getFirst(),SoundEvents.IRON_TRAPDOOR_CLOSE,SoundSource.BLOCKS,.62f,1.2f);
        level.gameEvent(player,GameEvent.BLOCK_PLACE,path.getFirst());
        player.containerMenu.broadcastChanges();
        return true;
    }
}
