package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A file rack clips to any free face of the changer. Its two trays
/// accept and return physical paper, never assembly materials.
public final class OrderRackBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private static final VoxelShape CORE = Shapes.or(
            box(1, 0, 1, 15, 3, 15), box(2, 3, 2, 14, 13, 14));
    // The bronze clip is intentionally off center: the feed gap stays
    // open above the forms even with the rack hanging under a changer.
    private static final VoxelShape NORTH = Shapes.or(CORE, box(2, 6, 0, 5, 9, 2));
    private static final VoxelShape EAST = Shapes.or(CORE, box(14, 6, 2, 16, 9, 5));
    private static final VoxelShape SOUTH = Shapes.or(CORE, box(11, 6, 14, 14, 9, 16));
    private static final VoxelShape WEST = Shapes.or(CORE, box(0, 6, 11, 2, 9, 14));
    private static final VoxelShape UP = Shapes.or(CORE, box(2, 13, 6, 5, 16, 9));

    public OrderRackBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace().getOpposite();
        BlockPos next = context.getClickedPos().relative(face);
        var level = context.getLevel();
        var peer = PowerCableBlock.loaded(level, next);
        if (peer == null || !(peer.getBlock() instanceof DieDrumBlock || peer.getBlock() instanceof MachiningControl))
            face = context.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, face);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case UP -> UP;
            case DOWN -> CORE;
        };
    }

    @Override public OrderRackEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new OrderRackEntity(pos, state);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof OrderRackEntity rack ? rack.signal() : 0;
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof OrderRackEntity rack) rack.step(server);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                               @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof OrderRackEntity rack)
            rack.wake(server, 2);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        return server.getBlockEntity(pos) instanceof OrderRackEntity rack ? rack.read()
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos,
                                                           boolean moved) {
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (held.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (hand != InteractionHand.MAIN_HAND || !held.is(ContentRegistry.SITE_DOCKET.get()))
            return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            if (!(server.getBlockEntity(pos) instanceof OrderRackEntity rack) || !rack.allowed(server, viewer))
                return InteractionResult.FAIL;
            viewer.sendOverlayMessage(rack.offer(held));
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            if (!(server.getBlockEntity(pos) instanceof OrderRackEntity rack) || !rack.allowed(server, viewer))
                return InteractionResult.FAIL;
            viewer.sendOverlayMessage(rack.take(viewer));
        }
        return InteractionResult.SUCCESS;
    }
}
