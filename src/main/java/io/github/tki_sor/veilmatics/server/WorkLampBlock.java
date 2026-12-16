package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Normally closed: a plain daylight detector lights the yard after dusk.
/// Reversing the relay turns the same shade into a machine or aisle indicator.
/// Neither mode needs a ticking lamp, a power graph edge or a block entity.
public sealed class WorkLampBlock extends Block implements PowerProbeItem.LocalReadout permits InsetLampBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final BooleanProperty FOLLOW = BooleanProperty.create("follow");
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateAll(
            Shapes.or(box(3, 3, 3, 13, 13, 11), box(5, 5, 11, 11, 11, 16)));

    public WorkLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN).setValue(LIT, true).setValue(FOLLOW, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, FOLLOW);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace())
                .setValue(LIT, !context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   @Nullable Orientation orientation, boolean moved) {
        if (level.isClientSide()) return;
        boolean lit = level.hasNeighborSignal(pos) == state.getValue(FOLLOW);
        if (lit != state.getValue(LIT)) level.setBlock(pos, state.setValue(LIT, lit), Block.UPDATE_CLIENTS);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return Component.translatable(state.getValue(FOLLOW)
                ? "status.veilmatics.lamp.indicator" : "status.veilmatics.lamp.ambient");
    }

    Component reverse(ServerLevel level, BlockPos pos, BlockState state) {
        boolean follow = !state.getValue(FOLLOW);
        var switched = state.setValue(FOLLOW, follow).setValue(LIT, level.hasNeighborSignal(pos) == follow);
        if (level.getBlockState(pos) == state && level.setBlock(pos, switched, Block.UPDATE_CLIENTS)) {
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .4F, follow ? .73F : .56F);
            return readStatus(level, pos, switched);
        }
        return Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }
}
