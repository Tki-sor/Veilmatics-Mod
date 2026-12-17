package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// An industrial floor becomes the solid lid of an otherwise unchanged service run.
/// Inserting conduit under a live track is one block replacement, never an air gap.
public final class RailSleeper {
    static final BooleanProperty PLATED = BooleanProperty.create("sleeper");

    private static final VoxelShape LID = Shapes.box(0, 13 / 16d, 0, 1, 1, 1);
    private static final Map<VoxelShape, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    static List<ModuleRule.Cost> cost(BlockState shell) {
        return shell.hasProperty(PLATED) && shell.getValue(PLATED)
                ? List.of(new ModuleRule.Cost(ContentRegistry.MILL_FLOOR_ITEM.get(), 1)) : List.of();
    }

    static VoxelShape shape(BlockState state, VoxelShape conduit) {
        return state.getValue(PLATED)
                ? SHAPES.computeIfAbsent(conduit, body -> Shapes.or(body, LID)) : conduit;
    }

    /// A null result delegates to ordinary placement. Only the two explicit
    /// combinations count: lid on exposed pipe/cable, or conduit through a track bed.
    public static @Nullable Preview preview(Level level, BlockPos hit, ItemStack held) {
        return preview(level, hit, held, null);
    }

    public static @Nullable Preview preview(Level level, BlockPos hit, ItemStack held, @Nullable Player actor) {
        boolean grating = held.is(ContentRegistry.SERVICE_DECK_ITEM.get());
        boolean floor = grating || held.is(ContentRegistry.MILL_FLOOR_ITEM.get());
        boolean wire = held.is(ContentRegistry.POWER_CABLE_ITEM.get());
        if (!floor && !wire && !held.is(ContentRegistry.FLUID_PIPE_ITEM.get())) return null;
        BlockState target = PowerCableBlock.loaded(level, hit);
        if (target == null) return null;
        BlockPos pos = hit;
        BlockState next;
        if (floor) {
            if (target.getBlock() instanceof ConduitBlock
                    || grating && Conduits.raw(target) != null || target.getBlock() instanceof SteamDuctBlock) {
                if (Conduits.deck(target)) return new Preview(pos.immutable(), target, true);
                var aim = WorkshopReach.bearing(actor);
                if (aim == null && actor != null) aim = actor.getDirection();
                int style = !grating ? 0 : aim != null && aim.getAxis() == Direction.Axis.X ? 1 : 2;
                var frame = ContentRegistry.CONDUIT.get().defaultBlockState().setValue(ConduitBlock.DECK, true)
                        .setValue(ConduitBlock.TREAD, style);
                return new Preview(pos.immutable(), frame, false);
            }
            if (!target.hasProperty(PLATED)) return null;
            if (target.getValue(PLATED)) return new Preview(pos, target, true);
            if (target.getValue(PipeBlock.UP)) return null;
            next = target.setValue(PLATED, true);
        } else {
            if (target.getBlock() instanceof BaseRailBlock) pos = hit.below();
            else if (!(level.getBlockState(hit.above()).getBlock() instanceof BaseRailBlock)) return null;
            var support = level.getBlockState(pos);
            if (support.hasProperty(PLATED) && support.getValue(PLATED)) return new Preview(pos, support, true);
            if (!support.is(ContentRegistry.MILL_FLOOR.get())) return null;
            var item = wire ? ContentRegistry.POWER_CABLE.get() : ContentRegistry.FLUID_PIPE.get();
            var bed = item.defaultBlockState().setValue(PLATED, true);
            next = wire ? PowerCableBlock.connections(level, pos, bed, Set.of())
                    : FluidPipeBlock.connections(level, pos, bed, Set.of());
        }
        return new Preview(pos.immutable(), next, false);
    }

    /// Keeping a completed fit as a consumed target prevents a held click
    /// from placing a second block on the track immediately after installation.
    public record Preview(BlockPos pos, BlockState state, boolean installed) {
        /// Elbows can enter the top three pixels even if both pipes are low.
        /// Check actual neighbour offsets, not just the nominal centres.
        public boolean blocked(Level level) {
            if (!(state.getBlock() instanceof ConduitBlock)) return false;
            var parts = Conduits.preview(level, pos);
            return parts.isEmpty() || !Conduits.fits(parts, true, false,
                    side -> Conduits.preview(level, pos.relative(side)));
        }
    }

    static @Nullable InteractionResult fit(UseOnContext context) {
        var actor = context.getPlayer();
        if (actor == null) return null;
        var level = context.getLevel();
        var held = context.getItemInHand();
        var hit = context.getClickedPos();
        var preview = preview(level, hit, held, actor);
        if (preview == null) return null;
        var pos = preview.pos();
        var next = preview.state();
        if (preview.installed() || preview.blocked(level) || !held.isComponentsPatchEmpty() || !actor.mayUseItemAt(pos, Direction.UP, held)
                || !level.isUnobstructed(next, pos, CollisionContext.empty())) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(actor instanceof ServerPlayer viewer) || !MachinePorts.permitted(viewer, server, pos)
                    || !MachinePorts.permitted(viewer, server, hit))
                return InteractionResult.FAIL;
            if (next.getBlock() instanceof ConduitBlock
                    ? !Conduits.set(server, pos, Conduits.preview(server, pos), true, ConduitBlock.tread(next))
                    : !server.setBlockAndUpdate(pos, next))
                return InteractionResult.FAIL;
            held.consume(1, actor);
            server.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .65f, 1.3f);
            server.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(actor, next));
        }
        return InteractionResult.SUCCESS;
    }

    private RailSleeper() {}
}
