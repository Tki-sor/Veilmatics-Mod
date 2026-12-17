package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.HoistChain;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Only settings that could be made with an empty hand and a plain sample.
/// Never bind a copied station to a live cable or attach a hoist to an
/// existing runway, even if a matching end happens to stand next to it.
final class LiftModules implements ModuleRule {
    /// Same geometry as RopeLoaderEntity: a station above always unloads
    /// first, even when a second station is mounted behind the tray.
    static int mouth(Level level, BlockPos pos, BlockState state, Direction face) {
        if (!(state.getBlock() instanceof RopeLoaderBlock)) return BeltSeam.UNKNOWN;
        if (state.getValue(RopeLoaderBlock.FACING) != face) return BeltSeam.CLOSED;
        var above = PowerCableBlock.loaded(level, pos.above());
        if (above == null) return BeltSeam.PENDING;
        if (above.getBlock() instanceof RopewayStationBlock) return BeltSeam.OUT;
        var rear = face.getOpposite();
        var station = PowerCableBlock.loaded(level, pos.relative(rear));
        return station != null && station.getBlock() instanceof RopewayStationBlock
                && station.getValue(RopewayStationBlock.FACING) == rear ? BeltSeam.IN : BeltSeam.PENDING;
    }

    @Override public boolean matches(BlockState state) {
        var block = state.getBlock();
        return block instanceof FreightDispatcherBlock || block instanceof RopeLoaderBlock
                || block instanceof RopeTurnBlock || block instanceof RopewayStationBlock || block instanceof RopeMastBlock
                || block instanceof BridgeCraneBlock
                || block instanceof CraneRailBlock || block instanceof CraneStopBlock || block instanceof CraneIndexerBlock
                || block instanceof TransportBlock.Lift || block instanceof LandingHeadBlock;
    }

    @Override public BlockState shell(BlockState live) {
        // Drop the arrival pulse, derive buffers after turning, and leave
        // both moving inventories in the world where the drawing was made.
        return ModuleRule.keep(live, BridgeCraneBlock.FACING, CraneRailBlock.AXIS, CraneStopBlock.SOURCE,
                CraneStopBlock.DROP, CraneIndexerBlock.POLICY, RopeLoaderBlock.LOT, TransportBlock.Lift.GEARED);
    }

    @Override public List<Cost> extras(BlockState shell, Note note) {
        return shell.getBlock() instanceof TransportBlock.Lift && shell.getValue(TransportBlock.Lift.GEARED)
                ? List.of(new Cost(ContentRegistry.STEEL_GEAR.get())) : List.of();
    }

    @Override public boolean complete(Source source) {
        var block = source.live().getBlock();
        if (block instanceof CraneRailBlock || block instanceof TransportBlock.Lift) return true;
        if (block instanceof FreightDispatcherBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof FreightDispatcherEntity;
        if (block instanceof RopeLoaderBlock)
            return TransportBlockEntity.present(source.level(), source.pos()) instanceof RopeLoaderEntity;
        if (block instanceof RopeTurnBlock) {
            var face = source.live().getValue(RopeTurnBlock.FACING);
            return source.inside(source.pos().above()) && source.inside(source.pos().relative(face))
                    && source.level().getBlockState(source.pos().above()).getBlock() instanceof RopewayStationBlock
                    && RopeTurnEntity.opposite(source.level(), source.pos(), face);
        }
        if (block instanceof CraneIndexerBlock) {
            var below = source.pos().below();
            return source.inside(below) && source.level().getBlockState(below).getBlock() instanceof BridgeCraneBlock;
        }
        if (block instanceof RopeMastBlock) {
            var foot = RopeMastBlock.foot(source.level(), source.pos());
            return foot != null && source.inside(foot);
        }
        var unit = TransportBlockEntity.present(source.level(), source.pos());
        if (block instanceof LandingHeadBlock)
            return unit instanceof TransportBlockEntity gate && (gate.filterKey() != null) == source.live().getValue(LandingHeadBlock.KEYED);
        if (block instanceof CraneStopBlock)
            return source.inside(source.pos().below()) && unit instanceof CraneStopEntity sign && sign.item() != Items.AIR;
        if (block instanceof BridgeCraneBlock)
            return unit instanceof BridgeCraneEntity hoist && hoist.selected() != Items.AIR;
        if (!(unit instanceof RopewayStationEntity post)) return false;
        if (source.level().getBlockState(source.pos().below()).getBlock() instanceof RopeTurnBlock
                && !source.inside(source.pos().below())) return false;
        int height = RopeMastBlock.height(source.level(), source.pos());
        for (int h = 1; h <= height; h++) if (!source.inside(source.pos().above(h))) return false;
        // A cut cable leaves a fresh terminal. A cut through a tower must
        // be redrawn: the selected sheaves would be at the wrong height.
        return post.span() == null || !source.inside(post.target())
                || post.mate(source.level()) != null && post.span().near() == height;
    }

    /// Local recovery must not strand a trolley, silently drop the balance
    /// of a paid stroke or leave a second player with one end of a link.
    /// Only evaluate the selected island and its immediate contacts. A bay
    /// under the hooks is separated from the rail by exactly one air gap.
    @Override public boolean removable(Source source) {
        if (!complete(source)) return false;
        var state = source.live();
        var block = state.getBlock();
        var pos = source.pos();
        for (var side : Direction.values()) {
            var p = pos.relative(side);
            if (!source.inside(p) && !clearToStrip(source, p, side == Direction.DOWN)) return false;
        }
        if (block instanceof BridgeCraneBlock || block instanceof CraneRailBlock) {
            var plate = PowerCableBlock.loaded(source.level(), pos.above());
            if (plate == null) return false;
            int depth = CraneStopBlock.depth(plate);
            for (int i = HoistChain.SHALLOW; i < depth; i++) {
                var gap = PowerCableBlock.loaded(source.level(), pos.below(i));
                if (gap == null || !gap.isAir()) return false;
            }
            var bay = pos.below(depth);
            if (!source.inside(bay) && !clearToStrip(source, bay, true)) return false;
            if (block instanceof CraneRailBlock) return true;
            return TransportBlockEntity.present(source.level(), pos) instanceof BridgeCraneEntity crane
                    && crane.parkedForRemoval();
        }
        // The adjacent station, not the weighing dial, owns live cargo.
        if (block instanceof FreightDispatcherBlock) return true;
        if (block instanceof RopeLoaderBlock)
            return TransportBlockEntity.present(source.level(), pos) instanceof RopeLoaderEntity loader && loader.empty();
        if (block instanceof RopeTurnBlock)
            return TransportBlockEntity.present(source.level(), pos) instanceof RopeTurnEntity tray && tray.empty();
        if (block instanceof CraneIndexerBlock) return !state.getValue(CraneIndexerBlock.TRIP);
        if (block instanceof CraneStopBlock) return !state.getValue(CraneStopBlock.ARRIVAL);
        if (block instanceof RopeMastBlock || block instanceof RopewayStationBlock) {
            var base = block instanceof RopeMastBlock ? RopeMastBlock.foot(source.level(), pos) : pos;
            return base != null && source.inside(base)
                    && TransportBlockEntity.present(source.level(), base) instanceof RopewayStationEntity station
                    && station.unriggedForRemoval();
        }
        if (block instanceof LandingHeadBlock && state.getValue(LandingHeadBlock.BYPASS)) return false;
        return (block instanceof TransportBlock.Lift || block instanceof LandingHeadBlock)
                && TransportBlockEntity.present(source.level(), pos) instanceof TransportBlockEntity lift
                && lift.cargo().isEmpty();
    }

    private static boolean clearToStrip(Source source, BlockPos p, boolean mayBeFloor) {
        var state = PowerCableBlock.loaded(source.level(), p);
        if (state == null) return false;
        if (state.isAir()) return true;
        if (state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.isSignalSource()) return false;
        return mayBeFloor && state.isFaceSturdy(source.level(), p, Direction.UP)
                && !(state.getBlock() instanceof TransportBlock);
    }

    private static int trimmedFeeder(Source source) {
        int mask = 0;
        for (var side : Direction.values()) {
            if (!PowerCableBlock.consumerPort(source.live(), side)) continue;
            var pos = source.pos().relative(side);
            if (source.inside(pos)) continue;
            var neighbor = PowerCableBlock.loaded(source.level(), pos);
            if (neighbor != null && PowerCableBlock.supplyPort(source.level(), pos, neighbor, side))
                mask |= ModuleRule.bit(side);
        }
        return mask;
    }

    private static int railCut(Source source) {
        int mask = 0;
        var axis = source.live().getValue(CraneRailBlock.AXIS);
        for (var side : List.of(axis.getNegative(), axis.getPositive())) {
            var next = source.pos().relative(side);
            if (!source.inside(next) && !CraneRailBlock.buffer(PowerCableBlock.loaded(source.level(), next), side))
                mask |= ModuleRule.bit(side);
        }
        return mask;
    }

    @Override public Note read(Source source) {
        if (source.live().getBlock() instanceof CraneRailBlock) return Note.of(railCut(source));
        var unit = TransportBlockEntity.present(source.level(), source.pos());
        if (unit instanceof TransportBlockEntity gate && source.live().getBlock() instanceof LandingHeadBlock)
            return gate.filterKey() == null ? Note.EMPTY : new Note(List.of(), List.of(gate.filterKey()));
        if (unit instanceof CraneStopEntity sign) return order(sign.item(), sign.goal(), 0);
        if (unit instanceof BridgeCraneEntity hoist)
            return order(hoist.selected(), hoist.batchLimit(), trimmedFeeder(source));
        if (unit instanceof RopewayStationEntity post) {
            var line = post.span();
            int feed = line == null || post.drive() ? trimmedFeeder(source) : 0;
            if (line == null || !source.inside(post.target())) return Note.of(0, 0, 0, feed);
            // Local run and rise are invariant under a quarter turn. New
            // stations negotiate their own link token only after placement.
            return Note.of(line.run(), line.rise(), post.drive() ? 1 : 0, feed, line.near(), line.far());
        }
        return Note.EMPTY;
    }

    private static Note order(@Nullable Item item, int count, int feed) {
        var names = item == null ? List.<Identifier>of()
                : List.of(BuiltInRegistries.ITEM.getKey(item));
        return new Note(List.of(item == null ? 0 : count, feed), names);
    }

    private static boolean plainOrder(Note note) {
        if (note.numbers().size() != 2 || (note.number(1) & ~63) != 0) return false;
        if (note.ids().isEmpty()) return note.number(0) == 0;
        return note.ids().size() == 1 && note.number(0) > 0 && note.number(0) <= 64
                && BuiltInRegistries.ITEM.getOptional(note.ids().getFirst()).orElse(Items.AIR) != Items.AIR;
    }

    @Override public int sockets(BlockState shell, Note note) {
        if (shell.getBlock() instanceof FreightDispatcherBlock)
            return ModuleRule.bit(shell.getValue(FreightDispatcherBlock.FACING));
        if (shell.getBlock() instanceof RopeLoaderBlock) return ModuleRule.bit(shell.getValue(RopeLoaderBlock.FACING));
        if (shell.getBlock() instanceof TransportBlock.Lift)
            return ModuleRule.bit(Direction.DOWN) | ModuleRule.bit(Direction.UP);
        if (shell.getBlock() instanceof LandingHeadBlock) {
            var face = shell.getValue(TransportBlock.FACING);
            return ModuleRule.bit(face) | ModuleRule.bit(face.getOpposite());
        }
        if (shell.getBlock() instanceof RopeMastBlock || shell.getBlock() instanceof CraneIndexerBlock
                || shell.getBlock() instanceof RopeTurnBlock) return 0;
        if (shell.getBlock() instanceof CraneStopBlock) return ModuleRule.bit(Direction.DOWN);
        if (shell.getBlock() instanceof CraneRailBlock) return note.number(0);
        var front = shell.getValue(BridgeCraneBlock.FACING);
        int ends = ModuleRule.bit(Direction.DOWN);
        if (shell.getBlock() instanceof BridgeCraneBlock) return ends | ModuleRule.bit(front) | note.number(1);
        int cable = note.number(0) == 0 ? ModuleRule.bit(front) : 0;
        return ends | cable | ModuleRule.bit(front.getOpposite()) | note.number(3);
    }

    static boolean fitted(BlockState state) {
        var block = state.getBlock();
        return block instanceof TransportBlock.Lift || block instanceof LandingHeadBlock
                || block instanceof RopeMastBlock || block instanceof RopewayStationBlock
                || block instanceof CraneRailBlock;
    }

    /// Keep internal buffers, landings and sheaves in the unpaid drawing.
    /// Never infer a contact outside the drawing until a site is quoted.
    static BlockState diagram(ModuleDrawing.Part part, Map<BlockPos, ModuleDrawing.Part> parts) {
        return fit(part.shape(), part.offset(), part.note(), p -> {
            var neighbor = parts.get(p);
            return neighbor == null ? null : neighbor.shape();
        });
    }

    @Override public BlockState place(Site site) {
        return fit(site.state(), site.pos(), site.note(), site::planned);
    }

    private static BlockState fit(BlockState state, BlockPos pos, Note note, Function<BlockPos, @Nullable BlockState> at) {
        if (state.getBlock() instanceof TransportBlock.Lift) {
            int mask = 0;
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = at.apply(pos.relative(side));
                mask = TransportBlock.Lift.contact(mask, side, next);
            }
            return state.setValue(TransportBlock.Lift.LANDINGS, mask);
        }
        if (state.getBlock() instanceof LandingHeadBlock) {
            // The old floor may have been forced to bypass. Re-read local
            // power after all shells are placed; the circuit is not copied.
            return state.setValue(LandingHeadBlock.KEYED, note.id(0) != null);
        }
        if (state.getBlock() instanceof RopeMastBlock || state.getBlock() instanceof RopewayStationBlock) {
            var next = at.apply(pos.above());
            return state.setValue(RopeMastBlock.CROWN, next == null || !(next.getBlock() instanceof RopeMastBlock));
        }
        if (!(state.getBlock() instanceof CraneRailBlock)) return state;
        for (var side : Direction.Plane.HORIZONTAL)
            state = CraneRailBlock.joint(state, side, at.apply(pos.relative(side)));
        return state;
    }

    @Override public boolean valid(Site site) {
        var block = site.state().getBlock();
        if (block instanceof TransportBlock.Lift) {
            int count = 1;
            for (var side : Direction.Plane.VERTICAL) {
                if (side == Direction.DOWN && site.state().getValue(TransportBlock.Lift.GEARED)) continue;
                for (int step = 1; count <= TransportBlock.Lift.MAX_HEIGHT; step++) {
                    var next = site.planned(site.pos().relative(side, step));
                    if (next == null || !(next.getBlock() instanceof TransportBlock.Lift)) break;
                    if (next.getValue(TransportBlock.Lift.GEARED)) {
                        if (side == Direction.DOWN) count++;
                        break;
                    }
                    count++;
                }
            }
            var cap = site.pos().above();
            var lid = site.planned(cap);
            if (lid == null) lid = PowerCableBlock.loaded(site.level(), cap);
            return count <= TransportBlock.Lift.MAX_HEIGHT && site.note().equals(Note.EMPTY)
                    && (lid == null || !lid.getValueOrElse(TransportBlock.UNDER, false));
        }
        if (block instanceof LandingHeadBlock)
            return site.note().numbers().isEmpty() && site.note().ids().size() <= 1;
        if (block instanceof CraneIndexerBlock) {
            var drive = site.planned(site.pos().below());
            return site.note().equals(Note.EMPTY) && drive != null && drive.getBlock() instanceof BridgeCraneBlock;
        }
        if (block instanceof CraneStopBlock) {
            for (int i = HoistChain.SHALLOW; i < CraneStopBlock.depth(site.state()); i++)
                if (!clear(site, site.pos().below(i + 1))) return false;
            var base = site.planned(site.pos().below());
            return base != null && base.getBlock() instanceof CraneRailBlock
                    && base.getValue(CraneRailBlock.AXIS) == site.state().getValue(CraneStopBlock.AXIS)
                    && plainOrder(site.note());
        }
        if (block instanceof RopeTurnBlock) {
            var face = site.state().getValue(RopeTurnBlock.FACING);
            var next = site.planned(site.pos().relative(face));
            var station = site.planned(site.pos().above());
            return site.note().equals(Note.EMPTY) && station != null && station.getBlock() instanceof RopewayStationBlock
                    && next != null && next.getBlock() instanceof RopeTurnBlock
                    && next.getValue(RopeTurnBlock.FACING) == face.getOpposite();
        }
        if (block instanceof RopeLoaderBlock || block instanceof FreightDispatcherBlock)
            return site.note().equals(Note.EMPTY);
        if (block instanceof RopewayStationBlock) return validLink(site);
        if (block instanceof RopeMastBlock) {
            if (!site.note().equals(Note.EMPTY)) return false;
            var facing = site.state().getValue(RopewayStationBlock.FACING);
            for (int i = 1; i <= RopeSpan.MAX_MAST; i++) {
                var below = site.planned(site.pos().below(i));
                if (below == null || !below.hasProperty(RopewayStationBlock.FACING)
                        || below.getValue(RopewayStationBlock.FACING) != facing) return false;
                if (below.getBlock() instanceof RopewayStationBlock) return true;
                if (!(below.getBlock() instanceof RopeMastBlock)) return false;
            }
            return false;
        }
        if (!clear(site, site.pos().below())) return false;
        if (block instanceof CraneRailBlock) return (site.note().number(0) & ~63) == 0;
        Direction front = site.state().getValue(BridgeCraneBlock.FACING);
        for (int steps = 1; steps <= OverheadTravel.MAX_SPAN + 1; steps++) {
            var next = site.planned(site.pos().relative(front, steps));
            if (!CraneRailBlock.continuous(next, front)) {
                if (next != null && next.getBlock() instanceof BridgeCraneBlock
                        && next.getValue(BridgeCraneBlock.FACING) == front.getOpposite()) return false;
                return plainOrder(site.note());
            }
        }
        return false;
    }

    private static boolean clear(Site site, BlockPos pos) {
        return !site.inside(pos) && TransportBlockEntity.available(site.level(), pos)
                && site.level().getWorldBorder().isWithinBounds(pos)
                && site.level().getBlockState(pos).isAir();
    }

    private static boolean validLink(Site site) {
        var note = site.note();
        int count = note.numbers().size();
        if (count != 4 && count != 6 || !note.ids().isEmpty() || (note.number(3) & ~63) != 0) return false;
        int run = note.number(0), rise = note.number(1), role = note.number(2);
        if (run == 0) return rise == 0 && role == 0 && count == 4;
        int near = note.number(4), far = note.number(5);
        if (!RopeSpan.fits(run, rise) || !RopeSpan.mast(near) || !RopeSpan.mast(far)
                || (role != 0 && role != 1)) return false;
        for (int h = 1; h <= near + 1; h++) {
            var piece = site.planned(site.pos().above(h));
            if ((piece != null && piece.getBlock() instanceof RopeMastBlock) != (h <= near)) return false;
        }
        var front = site.state().getValue(RopewayStationBlock.FACING);
        var other = site.pos().relative(front, run).above(rise + near - far);
        var end = site.planned(other);
        if (end == null || !(end.getBlock() instanceof RopewayStationBlock)
                || end.getValue(RopewayStationBlock.FACING) != front.getOpposite()
                || site.plannedNote(other).number(0) != run || site.plannedNote(other).number(1) != -rise
                || site.plannedNote(other).number(2) != 1 - role || site.plannedNote(other).number(4) != far
                || site.plannedNote(other).number(5) != near) return false;
        if (role == 0) return true;
        var line = new RopeSpan(run, rise, near, far);
        for (int i = 1; i < run; i++) {
            var pos = site.pos().relative(front, i);
            int top = line.ceiling(i);
            for (int dy = line.floor(i); dy <= top; dy++)
                if (!clear(site, pos.above(dy))) return false;
        }
        return true;
    }

    @Override public int conflict(Site site) {
        var block = site.state().getBlock();
        if (block instanceof TransportBlock.Lift || block instanceof LandingHeadBlock) return liftConflict(site);
        if (block instanceof FreightDispatcherBlock) {
            // A repeat cannot start pulling out of someone else's stock
            // just because a live bay happens to touch its outline.
            int mask = 0;
            for (var side : Direction.values()) {
                var p = site.pos().relative(side);
                if (site.inside(p)) continue;
                var adjacent = PowerCableBlock.loaded(site.level(), p);
                if (adjacent == null || ModuleLinks.dispatch(site.state(), side, adjacent)) mask |= ModuleRule.bit(side);
            }
            return mask;
        }
        if (block instanceof RopeLoaderBlock) {
            // Never attach to a real tray or start consuming a live belt
            // simply because the drawing ended one cell too early.
            int mask = 0;
            var face = site.state().getValue(RopeLoaderBlock.FACING);
            for (var side : List.of(face, face.getOpposite(), Direction.UP)) {
                var p = site.pos().relative(side);
                if (site.inside(p)) continue;
                var adjacent = PowerCableBlock.loaded(site.level(), p);
                if (adjacent == null || (side == face ? adjacent.getBlock() instanceof TransportBlock.Belt
                        : adjacent.getBlock() instanceof RopewayStationBlock)) mask |= ModuleRule.bit(side);
            }
            return mask;
        }
        if (block instanceof RopewayStationBlock && !site.inside(site.pos().below())) {
            var bed = PowerCableBlock.loaded(site.level(), site.pos().below());
            if (bed == null || bed.getBlock() instanceof RopeTurnBlock || bed.getBlock() instanceof RopeLoaderBlock) return ModuleRule.bit(Direction.DOWN);
        }
        if (block instanceof RopewayStationBlock) {
            var back = site.state().getValue(RopewayStationBlock.FACING).getOpposite();
            var p = site.pos().relative(back);
            if (!site.inside(p)) {
                var neighbor = PowerCableBlock.loaded(site.level(), p);
                if (neighbor == null || neighbor.getBlock() instanceof RopeLoaderBlock
                        || neighbor.getBlock() instanceof FreightDispatcherBlock
                        && ModuleLinks.dispatch(neighbor, back.getOpposite(), site.state())) return ModuleRule.bit(back);
            }
        }
        if (!(block instanceof CraneRailBlock || block instanceof BridgeCraneBlock)) return 0;
        int forbidden = 0;
        for (var side : Direction.Plane.HORIZONTAL) {
            if (block instanceof BridgeCraneBlock && site.state().getValue(BridgeCraneBlock.FACING) != side) continue;
            if (block instanceof CraneRailBlock && site.state().getValue(CraneRailBlock.AXIS) != side.getAxis()) continue;
            var pos = site.pos().relative(side);
            if (site.inside(pos)) continue;
            var neighbor = PowerCableBlock.loaded(site.level(), pos);
            if (neighbor == null || !CraneRailBlock.buffer(neighbor, side)) forbidden |= ModuleRule.bit(side);
        }
        return forbidden;
    }

    private static int liftConflict(Site site) {
        boolean shaft = site.state().getBlock() instanceof TransportBlock.Lift;
        int mask = 0;
        for (var side : Direction.values()) {
            if (!shaft && side != site.state().getValue(TransportBlock.FACING).getOpposite()) continue;
            var pos = site.pos().relative(side);
            if (site.inside(pos)) continue;
            var neighbor = PowerCableBlock.loaded(site.level(), pos);
            if (neighbor == null || (!shaft || side.getAxis().isVertical())
                    && neighbor.getBlock() instanceof TransportBlock.Lift
                    || shaft && TransportBlock.Lift.contact(0, side, neighbor) != 0)
                mask |= ModuleRule.bit(side);
        }
        return mask;
    }

    @Override public void ready(Site site) {
        if (!(site.state().getBlock() instanceof LandingHeadBlock)) return;
        var level = site.level();
        var live = level.getBlockState(site.pos());
        if (!(live.getBlock() instanceof LandingHeadBlock) || !level.isAreaLoaded(site.pos(), 2)) return;
        var state = live.setValue(LandingHeadBlock.BYPASS, level.hasNeighborSignal(site.pos()));
        if (live != state) level.setBlock(site.pos(), state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS
                | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
    }

    @Override public boolean install(Site site) {
        if (site.note().equals(Note.EMPTY) || site.state().getBlock() instanceof CraneRailBlock) return true;
        var unit = TransportBlockEntity.present(site.level(), site.pos());
        if (unit instanceof RopewayStationEntity post) {
            if (!validLink(site)) return false;
            if (site.note().number(2) == 0) return true;
            var note = site.note();
            var other = site.pos().relative(post.face(), note.number(0))
                    .above(note.number(1) + note.number(4) - note.number(5));
            return post.getBlockState() == place(site)
                    && RopeMastBlock.height(site.level(), site.pos()) == note.number(4)
                    && TransportBlockEntity.present(site.level(), other) instanceof RopewayStationEntity end
                    && end.face() == post.face().getOpposite()
                    && RopeMastBlock.height(site.level(), other) == note.number(5)
                    && post.link(site.level(), end) == RopewayStationEntity.State.READY;
        }
        if (site.state().getBlock() instanceof LandingHeadBlock)
            return unit instanceof TransportBlockEntity node && node.restoreFilter(site.note().id(0), 0);
        if (!plainOrder(site.note())) return false;
        if (site.note().ids().isEmpty()) return true;
        var requested = new ItemStack(BuiltInRegistries.ITEM.getOptional(site.note().ids().getFirst())
                .orElse(Items.AIR), site.note().number(0));
        if (unit instanceof BridgeCraneEntity hoist) hoist.sample(site.level(), requested);
        else if (unit instanceof CraneStopEntity sign) sign.configure(site.level(), requested);
        else return false;
        return true;
    }
}
