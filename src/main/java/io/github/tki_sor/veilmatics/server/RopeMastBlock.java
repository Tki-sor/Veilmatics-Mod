package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A bought, passive lift section. The crown and its two sheaves follow
/// the topmost joint. No extra inventory, ticker or remote block entity.
public final class RopeMastBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty CROWN = BooleanProperty.create("crown");
    private static final VoxelShape GUIDES = Shapes.or(
            box(0, 0, 0, 2, 16, 2), box(14, 0, 0, 16, 16, 2),
            box(0, 0, 14, 2, 16, 16), box(14, 0, 14, 16, 16, 16),
            box(0, 0, 0, 16, 1, 16));
    private static final VoxelShape HEAD = Shapes.or(GUIDES, box(0, 14, 0, 16, 16, 16));

    public RopeMastBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(RopewayStationBlock.FACING, Direction.NORTH)
                .setValue(CROWN, true));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RopewayStationBlock.FACING, CROWN);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(CROWN) ? HEAD : GUIDES;
    }

    public static int height(BlockGetter level, BlockPos base) {
        int n = 0;
        while (n < RopeSpan.MAX_MAST && level.getBlockState(base.above(n + 1)).getBlock() instanceof RopeMastBlock) n++;
        return n;
    }

    /// Position may be a proposed segment. All reads are vertical and thus
    /// stay within the same loaded chunk as the clicked part.
    public static @Nullable BlockPos foot(BlockGetter level, BlockPos pos) {
        for (int distance = 1; distance <= RopeSpan.MAX_MAST; distance++) {
            var down = pos.below(distance);
            var state = level.getBlockState(down);
            if (state.getBlock() instanceof RopewayStationBlock) return down;
            if (!(state.getBlock() instanceof RopeMastBlock)) return null;
        }
        return null;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return preview(context.getLevel(), context.getClickedPos());
    }

    public @Nullable BlockState preview(Level level, BlockPos pos) {
        var base = foot(level, pos);
        if (base == null || !(level.getBlockEntity(base) instanceof RopewayStationEntity station)) return null;
        var line = station.span();
        // Once paired, the cable length is fixed. Repair missing segments,
        // but never lift an installed cable through a cliff behind the player.
        if (line != null && pos.getY() - base.getY() > line.near()) return null;
        return defaultBlockState().setValue(RopewayStationBlock.FACING, station.face())
                .setValue(CROWN, !(level.getBlockState(pos.above()).getBlock() instanceof RopeMastBlock));
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return foot(level, pos) != null;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                               BlockPos pos, Direction side, BlockPos at, BlockState other, RandomSource rnd) {
        if (side == Direction.UP) return state.setValue(CROWN, !(other.getBlock() instanceof RopeMastBlock));
        if (side != Direction.DOWN) return state;
        if (!(other.getBlock() instanceof RopewayStationBlock || other.getBlock() instanceof RopeMastBlock))
            return Blocks.AIR.defaultBlockState();
        return state.setValue(RopewayStationBlock.FACING, other.getValue(RopewayStationBlock.FACING));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(RopewayStationBlock.FACING, rotation.rotate(state.getValue(RopewayStationBlock.FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(RopewayStationBlock.FACING, mirror.mirror(state.getValue(RopewayStationBlock.FACING)));
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = foot(level, pos);
        return base != null && level.getBlockEntity(base) instanceof RopewayStationEntity station
                ? station.readout() : Component.translatable("status.veilmatics.ropeway.mast");
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        var base = foot(level, pos);
        boolean rig = player.isSecondaryUseActive();
        if (base == null || !hit.getBlockPos().equals(pos) || !TransportBlock.canUseTransport(level, pos, player, rig)
                || !level.mayInteract(player, base)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(level.getBlockEntity(base) instanceof RopewayStationEntity station)) return InteractionResult.FAIL;
            player.sendOverlayMessage(rig ? station.rig(server, player) : station.readout());
        }
        return InteractionResult.SUCCESS;
    }
}
