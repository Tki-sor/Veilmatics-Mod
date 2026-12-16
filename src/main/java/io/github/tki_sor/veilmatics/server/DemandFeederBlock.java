package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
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


/// A belt-driven parts shuttle. Against a bin the nose follows the
/// clicked face, and against a belt it aims towards the belt.
public final class DemandFeederBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BASE = box(1, 0, 1, 15, 5, 15);
    private static final VoxelShape X = Shapes.or(BASE, box(0, 3, 2, 16, 8, 14), box(3, 8, 2, 13, 10, 14));
    private static final VoxelShape Z = Shapes.or(BASE, box(2, 3, 0, 14, 8, 16), box(2, 8, 3, 14, 10, 13));

    public DemandFeederBlock(Properties properties) {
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
        if (level.hasChunkAt(touched) && level.getBlockState(touched).is(ContentRegistry.BELT.get()))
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
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? X : Z;
    }

    @Override public DemandFeederEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DemandFeederEntity(pos, state);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof DemandFeederEntity feeder ? feeder.signal() : 0;
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof DemandFeederEntity feeder) feeder.step(server);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                               @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof DemandFeederEntity feeder)
            feeder.wake(server, 2);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        return server.getBlockEntity(pos) instanceof DemandFeederEntity feeder ? feeder.read()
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
                    || !hit.getBlockPos().equals(pos) || !(server.getBlockEntity(pos) instanceof DemandFeederEntity feeder))
                return InteractionResult.FAIL;
            feeder.index(server, viewer.isSecondaryUseActive());
            viewer.sendOverlayMessage(feeder.read());
        }
        return InteractionResult.SUCCESS;
    }
}
