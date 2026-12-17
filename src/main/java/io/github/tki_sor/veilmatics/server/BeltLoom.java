package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A flat track can lend its lower five pixels to a service trench. A
/// ramp, a hatch for an ascending lift, or a grate already owns that volume.
public final class BeltLoom {
    static final VoxelShape BRIDGE = Block.box(0, 5, 0, 16, 7, 16);

    private BeltLoom() {}

    /// -1 misses the whole assembly, 0 is the belt, positive ids are exposed services.
    static int pick(Level level, BlockPos pos, Player actor) {
        var start = actor.getEyePosition();
        var end = start.add(actor.getViewVector(1).scale(actor.blockInteractionRange() + 1));
        int id = Conduits.select(level, pos, start, end, 0);
        var track = BRIDGE.clip(start, end, pos);
        if (track == null) return id;
        var part = Conduits.find(level, pos, id);
        if (part == null) return 0;
        var pipe = Conduits.shape(level, pos, part).clip(start, end, pos);
        return pipe != null && start.distanceToSqr(pipe.getLocation()) < start.distanceToSqr(track.getLocation()) ? id : 0;
    }

    public static boolean supports(BlockState state) {
        return state.getBlock() instanceof TransportBlock.Belt
                && state.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.FLAT;
    }

    public static boolean clearBelow(Level level, BlockPos pos) {
        var below = PowerCableBlock.loaded(level, pos.below());
        return below != null && !(below.getBlock() instanceof TransportBlock.Lift)
                && ConveyorGeometry.raisedEnd(below) == null;
    }

    public static boolean canCover(Level level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof ConduitBlock)
                || state.getValue(ConduitBlock.DECK) || !clearBelow(level, pos)) return false;
        var parts = Conduits.at(level, pos);
        return !parts.isEmpty() && Conduits.fits(parts, false, true, d -> Conduits.at(level, pos.relative(d)));
    }

    /// Keep ordinary placement events, item checks and rollback snapshots.
    /// Do not release the old parts before setBlock takes its snapshot.
    static boolean cover(BlockPlaceContext context, BlockState state) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var stack = context.getItemInHand();
        if (!supports(state) || !canCover(level, pos)
                || stack.has(DataComponents.BLOCK_STATE) || stack.has(DataComponents.BLOCK_ENTITY_DATA)) return false;
        var parts = List.copyOf(Conduits.at(level, pos));
        var deck = state.setValue(TransportBlock.UNDER, true);
        if (!level.setBlock(pos, deck, Block.UPDATE_ALL_IMMEDIATE | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS)) return false;
        if (level.getBlockEntity(pos) instanceof TransportBlockEntity belt && belt.getBlockState().is(state.getBlock())) {
            belt.conduits().replace(parts);
            return true;
        }
        // An intervening block hook may have removed the new track. The
        // original order still owns every installed pipe, not the player.
        if (level instanceof ServerLevel server) restore(server, pos, parts);
        return false;
    }

    /// Player removal leaves the pipe run where it was. Cargo and drive
    /// use the original belt's normal harvest hooks; a blast still drops all.
    static boolean uncover(Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof TransportBlockEntity belt) || !supports(belt.getBlockState()))
            return false;
        var parts = belt.conduits().release();
        if (!level.removeBlock(pos, false)) {
            belt.conduits().replace(parts);
            return false;
        }
        if (level instanceof ServerLevel server) restore(server, pos, parts);
        return true;
    }

    private static void restore(ServerLevel level, BlockPos pos, List<LoomPart> parts) {
        if (parts.isEmpty()) return;
        if (level.isEmptyBlock(pos) && Conduits.set(level, pos, parts, false)) return;
        for (var part : parts) Block.popResource(level, pos, part.kind().item().getDefaultInstance());
    }

    /// Cache the union on a fitted belt, not on every track in a factory.
    static final class Clearance {
        private VoxelShape pipe = Shapes.empty();
        private VoxelShape result = BRIDGE;

        VoxelShape outline(VoxelShape shape) {
            if (pipe != shape) {
                result = Shapes.or(BRIDGE, shape);
                pipe = shape;
            }
            return result;
        }
    }
}
