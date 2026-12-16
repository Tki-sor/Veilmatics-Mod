package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CableFeed;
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
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A two-way cable stop. Dock behind a station to collect a batch from
/// one belt, or below the station to pay it out to a belt one item at a time.
public final class RopeLoaderBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public static final IntegerProperty LOT = IntegerProperty.create("lot", 0, 3);

    public static int batch(BlockState state) {
        return CableFeed.batch(state.getValue(LOT));
    }

    public RopeLoaderBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LOT, 2));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LOT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Block.box(0, 0, 0, 16, 13, 16);
    }

    /// One nearby, aligned station or one belt can choose the mouth for
    /// us. More than one is ambiguous; preserve the user's requested side.
    public static BlockState aim(Level level, BlockPos pos, BlockState table, Direction manual) {
        Direction station = null;
        Direction belt = null;
        boolean multiple = false;
        var roof = PowerCableBlock.loaded(level, pos.above());
        boolean unload = roof != null && roof.getBlock() instanceof RopewayStationBlock;
        for (var toward : Direction.Plane.HORIZONTAL) {
            var state = PowerCableBlock.loaded(level, pos.relative(toward));
            if (state == null) continue;
            if (!unload && state.getBlock() instanceof RopewayStationBlock
                    && state.getValue(RopewayStationBlock.FACING) == toward) {
                if (station != null) return table.setValue(FACING, manual);
                station = toward;
            }
            if (state.getBlock() instanceof TransportBlock.Belt
                    && (TransportBlock.output(state) == toward.getOpposite()) != unload) {
                if (belt != null) multiple = true;
                belt = toward;
            }
        }
        return table.setValue(FACING, station != null ? station.getOpposite()
                : belt != null && !multiple ? belt : manual);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return aim(context.getLevel(), context.getClickedPos(), defaultBlockState(), context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public RopeLoaderEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RopeLoaderEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var table = RopeLoaderEntity.at(level, pos);
        if (table != null) table.step(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var table = RopeLoaderEntity.at(level, pos);
        return table == null ? Component.translatable("status.veilmatics.power_probe.unloaded") : table.readout(level);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        boolean setting = player.isSecondaryUseActive();
        boolean dial = !setting && hit.getDirection() == Direction.UP;
        if (!TransportBlock.canUseTransport(level, pos, player, setting || dial) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            var table = RopeLoaderEntity.at(server, pos);
            if (table == null || table.getBlockState() != state || !player.getMainHandItem().isEmpty())
                return InteractionResult.FAIL;
            if (setting && table.empty()) {
                var next = state.setValue(FACING, state.getValue(FACING).getClockWise());
                if (!level.setBlock(pos, next, Block.UPDATE_ALL)) return InteractionResult.FAIL;
            } else if (setting) table.takeBack(server, player);
            else if (dial && !table.belowStation(server)) {
                if (!level.setBlock(pos, state.cycle(LOT), Block.UPDATE_ALL)) return InteractionResult.FAIL;
                if (RopeLoaderEntity.at(server, pos) == table) table.adjusted(server);
            }
            player.sendOverlayMessage(readStatus(server, pos, level.getBlockState(pos)));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof RopeLoaderEntity table ? table.signal(level.getGameTime()) : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
