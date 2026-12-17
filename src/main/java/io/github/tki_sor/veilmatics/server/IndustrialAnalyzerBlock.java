package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.Map;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class IndustrialAnalyzerBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final Map<Direction, VoxelShape> SHAPE = Shapes.rotateHorizontal(Shapes.or(
            box(0, 0, 0, 16, 7, 16), box(1, 7, 9, 15, 13, 15),
            box(5, 8, 4, 12, 16, 11), box(10, 12, 9, 14, 15, 14)));

    public IndustrialAnalyzerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) SampleTrackBlock.BANK.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        SampleTrackBlock.BANK.changed(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }

    @Override public boolean acceptsPower(BlockState state, Direction side) { return true; }

    @Override public AnalyzerEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AnalyzerEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof AnalyzerEntity analyzer) analyzer.step(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof AnalyzerEntity analyzer ? analyzer.status(level)
                : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.is(ContentRegistry.POWER_PROBE.get())
                || stack.is(ContentRegistry.PHASE_LENS_ITEM.get())
                || !stack.isEmpty() && player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer worker) {
            if (!MachinePorts.permitted(worker, server, pos) || !hit.getBlockPos().equals(pos)
                    || !(server.getBlockEntity(pos) instanceof AnalyzerEntity analyzer)) return InteractionResult.FAIL;
            return analyzer.use(server, worker, stack);
        }
        return InteractionResult.SUCCESS;
    }
}
