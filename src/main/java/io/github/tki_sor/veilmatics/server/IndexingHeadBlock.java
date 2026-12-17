package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// One pinion side points towards its parent, so a saddle cannot belong to two beds.
public final class IndexingHeadBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final Direction[] EDGES = { Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST };
    private static final VoxelShape SHELL = box(1, 0, 1, 15, 11, 15);
    public static final int MAX = 4;

    public IndexingHeadBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace();
        var root = face.getAxis().isHorizontal() ? face.getOpposite() : context.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, root);
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    /// A nibble stores the parent seat and the quarter turn. Zero terminates
    /// the rack. The stock spindle is slot 0; its side remains free to feed.
    public static int size(int rack) {
        return rack == 0 ? 1 : rack < 16 ? 2 : rack < 256 ? 3 : 4;
    }

    public static int parent(int rack, int slot) {
        int joint = (rack >>> (4 * (slot - 1)) & 15) - 1;
        return Math.clamp(joint >> 2, 0, slot - 1);
    }

    public static Direction offset(int rack, int slot) {
        return EDGES[((rack >>> (4 * (slot - 1))) - 1) & 3];
    }

    public static int x(int rack, int slot) {
        int x = 0;
        for (; slot > 0; slot = parent(rack, slot)) x += offset(rack, slot).getStepX();
        return x;
    }

    public static int z(int rack, int slot) {
        int z = 0;
        for (; slot > 0; slot = parent(rack, slot)) z += offset(rack, slot).getStepZ();
        return z;
    }

    public static int rack(Level level, BlockPos center) {
        return rack(level, center, null);
    }

    static int rack(Level level, BlockPos center, java.util.function.@Nullable Predicate<BlockPos> inside) {
        int rack = 0, count = 1;
        /// Only arrows aimed at a reached seat are traversed. A closed ring
        /// cannot be reached from a drive and unloaded chunks are left alone.
        var p = new BlockPos.MutableBlockPos();
        for (int parent = 0; parent < count; ++parent) {
            int x = center.getX() + x(rack, parent), z = center.getZ() + z(rack, parent);
            for (int side = 0; side < 4; side++) {
                var dir = EDGES[side];
                p.set(x + dir.getStepX(), center.getY(), z + dir.getStepZ());
                if (inside != null && !inside.test(p)) continue;
                var state = PowerCableBlock.loaded(level, p);
                if (state == null || !(state.getBlock() instanceof IndexingHeadBlock)
                        || state.getValue(FACING) != dir.getOpposite()) continue;
                rack |= (1 + 4 * parent + side) << (4 * (count - 1));
                if (++count == MAX) return rack;
            }
        }
        return rack;
    }

    private static @Nullable BlockPos attached(ServerLevel world, BlockPos pos, BlockState state) {
        var at = pos;
        for (int hop = 1; hop < MAX; ++hop) {
            at = at.relative(state.getValue(FACING));
            var next = PowerCableBlock.loaded(world, at);
            if (next == null) return null;
            if (next.getBlock() instanceof GearLatheBlock) {
                int rack = rack(world, at);
                for (int i = 1; i < size(rack); i++) {
                    if (at.offset(x(rack, i), 0, z(rack, i)).equals(pos)) return at;
                }
                return null;
            }
            if (!(next.getBlock() instanceof IndexingHeadBlock)) return null;
            state = next;
        }
        return null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var base = attached(server, pos, state);
            if (base != null && MachinePorts.permitted(actor, server, base)) MachinePortsMenu.open(actor, base);
            else actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = attached(level, pos, state);
        return base == null ? Component.translatable(GearLatheBlock.KEY + "detached")
                : GearLatheBlock.status(level, base);
    }
}
