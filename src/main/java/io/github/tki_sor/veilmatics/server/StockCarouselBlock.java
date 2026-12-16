package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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


/// Front shoe seats on a demand feeder, all other sides can run the drive.
public final class StockCarouselBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BODY = Shapes.or(
            box(1, 0, 1, 15, 5, 15), box(0, 4, 4, 16, 7, 12), box(4, 4, 0, 12, 7, 16),
            box(2, 7, 2, 14, 11, 14), box(5, 11, 5, 11, 13, 11));

    public StockCarouselBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        if (!side.getAxis().isHorizontal()) side = context.getHorizontalDirection();
        BlockPos touched = context.getClickedPos().relative(side.getOpposite());
        var level = context.getLevel();
        if (level.hasChunkAt(touched) && level.getBlockState(touched).is(ContentRegistry.DEMAND_FEEDER.get()))
            side = side.getOpposite();
        return defaultBlockState().setValue(FACING, side);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public boolean acceptsPower(BlockState state, Direction side) {
        return side != state.getValue(FACING);
    }

    @Override public StockCarouselEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StockCarouselEntity(pos, state);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof StockCarouselEntity carousel ? carousel.signal() : 0;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                               @Nullable Orientation orientation, boolean moved) {
        if (!(level instanceof ServerLevel server)) return;
        BlockPos front = pos.relative(state.getValue(FACING));
        if (TransportBlockEntity.available(server, front)
                && TransportBlockEntity.present(server, front) instanceof DemandFeederEntity head) head.wake(server, 2);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        return server.getBlockEntity(pos) instanceof StockCarouselEntity carousel ? carousel.read()
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos,
                                                           boolean moved) {
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            if (!player.mayBuild() || player.isSpectator() || !player.isAlive() || !level.mayInteract(player, pos)
                    || player.level() != server || !player.isWithinBlockInteractionRange(pos, 0.0)
                    || !hit.getBlockPos().equals(pos) || !(server.getBlockEntity(pos) instanceof StockCarouselEntity carousel))
                return InteractionResult.FAIL;
            if (viewer.isSecondaryUseActive() && carousel.takeBack(server, viewer)) return InteractionResult.SUCCESS;
            viewer.sendOverlayMessage(carousel.read());
        }
        return InteractionResult.SUCCESS;
    }
}
