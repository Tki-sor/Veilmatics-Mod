package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A stove belongs to precisely one course, even when the next furnace is two
/// blocks away. The vertical seams join visually but never share that ownership.
public final class BlastStoveBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty HEAD = BooleanProperty.create("hood");
    public static final BooleanProperty FOOT = BooleanProperty.create("heel");
    private static final Direction[] RADIAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final VoxelShape[] SHAPES = {
            box(1, 0, 3, 15, 16, 16), box(0, 0, 1, 13, 16, 15),
            box(1, 0, 0, 15, 16, 13), box(3, 0, 1, 16, 16, 15)
    };

    private final boolean winding;

    public BlastStoveBlock(Properties properties) { this(properties, false); }

    public BlastStoveBlock(Properties properties, boolean winding) {
        super(properties);
        this.winding = winding;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HEAD, true).setValue(FOOT, true));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HEAD, FOOT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[(state.getValue(FACING).get2DDataValue() + 2) & 3];
    }

    public static Direction radial(int bit) { return RADIAL[bit & 3]; }

    boolean joined(@Nullable BlockState state, Direction side) {
        return state != null && state.is(this) && state.getValue(FACING) == side;
    }

    /// The caller has measured the column. A missing neighbouring chunk is not
    /// an empty wing: skip the heat instead of covertly shrinking its batch.
    static int banks(Level level, BlockPos base, int height) {
        int both = mounts(level, base, height);
        return both < 0 ? -1 : both & 0xfff;
    }

    static int mounts(Level level, BlockPos base, int height) {
        int mask = 0;
        for (int bit = 0; bit < height * 4; bit++) {
            var side = radial(bit);
            var state = PowerCableBlock.loaded(level, base.above(1 + bit / 4).relative(side));
            if (state == null) return -1;
            if (state.getBlock() instanceof BlastStoveBlock bank && bank.joined(state, side))
                mask |= 1 << (bit + (bank.winding ? 12 : 0));
        }
        return mask;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return preview(context.getLevel(), context.getClickedPos(), context.getClickedFace());
    }

    public @Nullable BlockState preview(Level level, BlockPos pos, Direction preference) {
        Direction side = preference.getAxis().isHorizontal() && course(level, pos, preference) ? preference : null;
        if (side == null) for (var face : RADIAL) {
            if (!course(level, pos, face)) continue;
            if (side != null) return null;
            side = face;
        }
        if (side == null) return null;
        return defaultBlockState().setValue(FACING, side)
                .setValue(HEAD, !joined(PowerCableBlock.loaded(level, pos.above()), side))
                .setValue(FOOT, !joined(PowerCableBlock.loaded(level, pos.below()), side));
    }

    private static boolean course(Level level, BlockPos pos, Direction side) {
        var state = PowerCableBlock.loaded(level, pos.relative(side.getOpposite()));
        return state != null && state.getBlock() instanceof BlastSectionBlock;
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        var back = state.getValue(FACING).getOpposite();
        return level.getBlockState(pos.relative(back)).getBlock() instanceof BlastSectionBlock;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader world, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos otherPos, BlockState other, RandomSource random) {
        var face = state.getValue(FACING);
        if (side == face.getOpposite() && !(other.getBlock() instanceof BlastSectionBlock))
            return Blocks.AIR.defaultBlockState();
        if (side == Direction.UP) return state.setValue(HEAD, !joined(other, face));
        if (side == Direction.DOWN) return state.setValue(FOOT, !joined(other, face));
        return state;
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var side = state.getValue(FACING);
        var target = pos.relative(side.getOpposite());
        var section = PowerCableBlock.loaded(level, target);
        if (section != null && section.getBlock() instanceof BlastSectionBlock part)
            return part.readStatus(level, target, section);
        return Component.translatable(BlastFoundryBlock.KEY + "missing");
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
