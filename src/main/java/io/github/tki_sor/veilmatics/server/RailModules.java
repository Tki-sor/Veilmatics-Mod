package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.RailBill;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// A yard is a surveyed track and its equipment. The minecart, a detector
/// pulse, the train now occupying the crossover, and any paid motion all
/// belong to the railway in the world, not to its drawing.
final class RailModules implements ModuleRule {
    static boolean track(@Nullable BlockState rail) {
        return rail != null && (rail.is(Blocks.RAIL) || rail.is(Blocks.POWERED_RAIL) || rail.is(Blocks.DETECTOR_RAIL));
    }

    @Override public boolean matches(BlockState state) {
        var b = state.getBlock();
        return track(state) || b instanceof ShuttleDockBlock || b instanceof WaysideLoaderBlock
                || b instanceof LoadingYokeBlock || b instanceof PointStandBlock;
    }

    @Override public BlockState shell(BlockState live) {
        if (live.getBlock() instanceof BaseRailBlock rail)
            return ModuleRule.keep(live, rail.getShapeProperty());
        return ModuleRule.keep(live, ShuttleDockBlock.FACING, WaysideLoaderBlock.RESERVE);
    }

    @Override public BlockState rotate(BlockState shell, Rotation rotation) {
        return track(shell) ? shell.rotate(rotation) : ModuleRule.turn(shell, rotation);
    }

    private static boolean facing(@Nullable BlockState state, Class<?> type, Direction side) {
        return state != null && type.isInstance(state.getBlock()) && state.getValue(ShuttleDockBlock.FACING) == side;
    }

    private static RailShape straight(Direction dir) {
        return dir.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
    }

    private static boolean straight(@Nullable BlockState rail, Direction dir) {
        return track(rail) && rail.getValue(((BaseRailBlock)rail.getBlock()).getShapeProperty()) == straight(dir);
    }

    /// A cut may shorten a running line, but it must not shear a sensor
    /// off either of its arms, turn a through station into a buffer, or
    /// leave half a travelling beam suspended over the loading gauge.
    private static boolean frame(BlockState part, BlockPos p, Function<BlockPos, BlockState> at) {
        if (track(part)) return true;
        var face = part.getValue(ShuttleDockBlock.FACING);
        var tile = p.relative(face);
        var rail = at.apply(tile);
        if (part.getBlock() instanceof PointStandBlock)
            return rail != null && rail.is(Blocks.RAIL)
                    && straight(at.apply(tile.relative(face)), face)
                    && straight(at.apply(tile.relative(face.getClockWise())), face.getClockWise())
                    && straight(at.apply(tile.relative(face.getCounterClockWise())), face.getCounterClockWise());
        if (part.getBlock() instanceof LoadingYokeBlock)
            return facing(at.apply(p.below()), WaysideLoaderBlock.class, face)
                    && facing(at.apply(tile.relative(face)), LoadingYokeBlock.class, face.getOpposite());
        if (part.getBlock() instanceof WaysideLoaderBlock)
            return facing(at.apply(p.below()), ShuttleDockBlock.class, face);
        var top = at.apply(p.above());
        if (top == null) return rail != null && rail.is(Blocks.RAIL) && straight(rail, face);
        if (!facing(top, WaysideLoaderBlock.class, face) || rail == null
                || !rail.is(Blocks.DETECTOR_RAIL) || !straight(rail, face.getClockWise())) return false;
        var other = at.apply(tile.relative(face));
        return !facing(other, ShuttleDockBlock.class, face.getOpposite())
                || facing(at.apply(p.above(2)), LoadingYokeBlock.class, face);
    }

    @Override public boolean complete(Source src) {
        var p = src.pos();
        if (!frame(src.live(), p, x -> src.inside(x) ? src.level().getBlockState(x) : null)) return false;
        var b = src.live().getBlock();
        if (b instanceof WaysideLoaderBlock && !src.inside(p.above())
                && src.level().getBlockState(p.above()).getBlock() instanceof LoadingYokeBlock) return false;
        return !(b instanceof ShuttleDockBlock || b instanceof PointStandBlock)
                || TransportBlockEntity.present(src.level(), p) != null;
    }

    private static Note controls(int setting, int flag, @Nullable Item sample) {
        return new Note(List.of(setting, flag), sample == null ? List.of()
                : List.of(BuiltInRegistries.ITEM.getKey(sample)));
    }

    @Override public Note read(Source src) {
        if (src.live().getBlock() instanceof ShuttleDockBlock
                && TransportBlockEntity.present(src.level(), src.pos()) instanceof ShuttleDockEntity dock)
            return controls(dock.dial(), dock.dispatchSettings(), dock.ticket());
        if (src.live().getBlock() instanceof PointStandBlock
                && TransportBlockEntity.present(src.level(), src.pos()) instanceof PointStandEntity stand)
            return controls(stand.control(), 0, stand.ticket());
        return Note.EMPTY;
    }

    private static @Nullable Item filter(Note note) {
        return note.ids().isEmpty() ? null : BuiltInRegistries.ITEM.getOptional(note.ids().getFirst()).orElse(Items.AIR);
    }

    private static boolean controls(Site site) {
        var note = site.note();
        var b = site.state().getBlock();
        if (!(b instanceof ShuttleDockBlock || b instanceof PointStandBlock)) return note.equals(Note.EMPTY);
        if (note.numbers().size() != 2 || note.ids().size() > 1) return false;
        var item = filter(note);
        if (item != null && (item == Items.AIR || CraneManifest.article(item.getDefaultInstance()) != item)) return false;
        int dispatch=note.number(1);
        return b instanceof ShuttleDockBlock
                ? note.number(0) == RailBill.clamp(note.number(0))
                  && ShuttleDockEntity.validDispatch(note.number(0),dispatch,item)
                : note.number(0) >= 0 && note.number(0) <= 2 && note.number(1) == 0;
    }

    private static boolean vacant(Site site, BlockPos p) {
        var block = site.planned(p);
        if (block == null) block = PowerCableBlock.loaded(site.level(), p);
        return block != null && block.getCollisionShape(site.level(), p).isEmpty();
    }

    private static boolean bed(Site site, BlockPos p) {
        var block = site.planned(p);
        if (block == null) block = PowerCableBlock.loaded(site.level(), p);
        return block != null && block.isFaceSturdy(site.level(), p, Direction.UP, SupportType.RIGID);
    }

    private static boolean supported(Site site) {
        var p = site.pos();
        var shell = site.state();
        var rail = (BaseRailBlock)shell.getBlock();
        var high = switch (shell.getValue(rail.getShapeProperty())) {
            case ASCENDING_NORTH -> Direction.NORTH;
            case ASCENDING_SOUTH -> Direction.SOUTH;
            case ASCENDING_EAST -> Direction.EAST;
            case ASCENDING_WEST -> Direction.WEST;
            default -> null;
        };
        return bed(site, p.below()) && (high == null || bed(site, p.relative(high)));
    }

    @Override public ModuleIssue readiness(Site site) {
        var p = site.pos();
        var part = site.state();
        if (!controls(site) || !frame(part, p, site::planned)) return ModuleIssue.SPLIT;
        if (track(part)) {
            if (!supported(site)) return ModuleIssue.SUPPORT;
            if (!vacant(site, p.above()) || !site.level().getEntitiesOfClass(AbstractMinecart.class,
                    new AABB(p).deflate(.01), AbstractMinecart::isAlive).isEmpty()) return ModuleIssue.RAIL_ROOM;
        } else if (part.getBlock() instanceof LoadingYokeBlock) {
            var pivot = p.relative(part.getValue(WaysideLoaderBlock.FACING));
            if (site.inside(pivot) || !site.level().isEmptyBlock(pivot)) return ModuleIssue.RAIL_ROOM;
        } else if (part.getBlock() instanceof ShuttleDockBlock) {
            if (!site.inside(p.above()) && !vacant(site, p.above())) return ModuleIssue.RAIL_ROOM;
            var dir = part.getValue(ShuttleDockBlock.FACING);
            var peer = p.relative(dir, 2);
            if (site.inside(p.above()) && !site.inside(peer)
                    && facing(PowerCableBlock.loaded(site.level(), peer), ShuttleDockBlock.class, dir.getOpposite()))
                return ModuleIssue.CROSSED;
        }
        return ModuleIssue.CLEAR;
    }

    @Override public boolean install(Site site) {
        if (readiness(site) != ModuleIssue.CLEAR) return false;
        var state = site.state();
        var note = site.note();
        if (state.getBlock() instanceof ShuttleDockBlock)
            return TransportBlockEntity.present(site.level(), site.pos()) instanceof ShuttleDockEntity dock
                    && dock.prime(note.number(0), note.number(1), filter(note));
        if (state.getBlock() instanceof PointStandBlock)
            return TransportBlockEntity.present(site.level(), site.pos()) instanceof PointStandEntity stand
                    && stand.prime(note.number(0), filter(note));
        return true;
    }

    @Override public void ready(Site site) {
        if (site.state().getBlock() instanceof ShuttleDockBlock || site.state().getBlock() instanceof PointStandBlock)
            site.level().blockEntityChanged(site.pos());
    }

    @Override public boolean removable(Source source) {
        var level = source.level();
        var p = source.pos();
        var state = source.live();
        if (track(state)) {
            if (!level.getEntitiesOfClass(AbstractMinecart.class,
                    new AABB(p).inflate(.05, .75, .05), AbstractMinecart::isAlive).isEmpty()) return false;
            for (var side : Direction.Plane.HORIZONTAL) {
                var next = p.relative(side);
                if (source.inside(next)) continue;
                var other = level.getBlockState(next);
                if (facing(other, ShuttleDockBlock.class, side.getOpposite())
                        || facing(other, PointStandBlock.class, side.getOpposite())) return false;
            }
        } else if (state.getBlock() instanceof ShuttleDockBlock)
            return TransportBlockEntity.present(level, p) instanceof ShuttleDockEntity dock && dock.stowed();
        else if (state.getBlock() instanceof PointStandBlock)
            return TransportBlockEntity.present(level, p) instanceof PointStandEntity points && points.stowed();
        return true;
    }
}
