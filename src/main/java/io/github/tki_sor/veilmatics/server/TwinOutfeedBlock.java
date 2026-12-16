package io.github.tki_sor.veilmatics.server;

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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A removable, spring-driven split apron for the finishing die. The two
/// discharge guides are adjustable independently of the casting's direction.
public final class TwinOutfeedBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACE = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 9, 16);

    public TwinOutfeedBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACE, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        // When fitted against the die itself, the intake should start on it.
        var wall = context.getClickedFace();
        var rear = context.getClickedPos().relative(wall.getOpposite());
        var front = wall.getAxis().isHorizontal() && context.getLevel().hasChunkAt(rear)
                && context.getLevel().getBlockState(rear).getBlock() instanceof JigTableBlock
                ? wall : context.getHorizontalDirection();
        return defaultBlockState().setValue(FACE, front);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACE, rotation.rotate(state.getValue(FACE)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACE)));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext hit) {
        return BED;
    }

    @Override public TwinOutfeedEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TwinOutfeedEntity(pos, state);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos,
                                                          boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        MachinePorts.removed(level, pos);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction face) {
        return level.getBlockEntity(pos) instanceof TwinOutfeedEntity table ? table.signal() : 0;
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (server.getBlockEntity(pos) instanceof TwinOutfeedEntity table) table.stroke(server);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof TwinOutfeedEntity table && table.active(level)
                ? table.read(level) : state.getBlock().getName();
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            if (!viewer.mayBuild() || viewer.isSpectator() || !viewer.isWithinBlockInteractionRange(pos, 0)
                    || !server.mayInteract(viewer, pos) || !(server.getBlockEntity(pos) instanceof TwinOutfeedEntity table)
                    || !table.active(server)) return InteractionResult.FAIL;
            if (viewer.isSecondaryUseActive()) viewer.sendOverlayMessage(table.recover(server, viewer));
            else if (hit.getDirection() == Direction.UP) viewer.sendOverlayMessage(table.toggle(server));
            else if (!MachinePortsMenu.open(viewer, pos)) viewer.sendOverlayMessage(table.read(server));
        }
        return InteractionResult.SUCCESS;
    }
}
