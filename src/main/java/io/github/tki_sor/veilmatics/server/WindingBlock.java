package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SpanLoss;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// An extra winding sits on each existing crossarm. The base fixes the tower
/// axis and polarity; the new local outlet can face forward or straight up.
public final class WindingBlock extends SpanMastBlock {
    static final BooleanProperty LINK = BooleanProperty.create("assist");
    private static final Map<Direction, VoxelShape> CASING = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 2, 15, 3, 14), box(1, 3, 3, 15, 10, 14), box(1, 10, 7, 15, 11, 13),
            box(2, 11, 7, 6, 15, 13), box(10, 11, 7, 14, 15, 13), box(5, 5, 0, 11, 10, 3)));
    private static final Map<Direction, VoxelShape> TOP = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 2, 15, 3, 14), box(1, 3, 3, 15, 10, 14), box(1, 10, 7, 15, 11, 13),
            box(2, 11, 7, 6, 15, 13), box(10, 11, 7, 14, 15, 13), box(6, 10, 6, 10, 16, 10)));

    public WindingBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LINK, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LINK);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(DOWN) ? TOP : CASING).get(state.getValue(FACING));
    }

    static boolean base(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof SpanMastBlock && !(state.getBlock() instanceof WindingBlock);
    }

    static boolean fitted(@Nullable BlockState lower, @Nullable BlockState top) {
        return base(lower) && top != null && top.getBlock() instanceof WindingBlock
                && top.getValue(FACING) == lower.getValue(FACING)
                && top.getValue(RECEIVE) == lower.getValue(RECEIVE);
    }

    private static BlockState follow(BlockState upper, BlockState base) {
        return upper.setValue(FACING, base.getValue(FACING)).setValue(RECEIVE, base.getValue(RECEIVE));
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return base(level.getBlockState(pos.below()));
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                     BlockPos pos, Direction side, BlockPos adjacent, BlockState neighbor, RandomSource random) {
        if (side != Direction.DOWN) return state;
        return base(neighbor) ? follow(state, neighbor) : Blocks.AIR.defaultBlockState();
    }

    @Override
    public BlockState orient(Level level, BlockPos pos, Direction facing, boolean manual) {
        var support = PowerCableBlock.loaded(level, pos.below());
        if (!base(support)) return defaultBlockState();
        var lead = PowerCableBlock.loaded(level, pos.above());
        return follow(defaultBlockState(), support).setValue(DOWN,
                lead != null && lead.getBlock() instanceof PowerCableBlock);
    }

    static Component performance(ServerLevel level, BlockPos pos, BlockState state, BlockPos mate, Run run) {
        boolean upper = state.getBlock() instanceof WindingBlock;
        boolean drop = state.getValue(RECEIVE);
        var base = upper ? pos.below() : pos;
        var far = upper ? mate.below() : mate;
        int own = PowerCircuit.actualW(level, base) + PowerCircuit.actualW(level, base.above());
        int remote = PowerCircuit.actualW(level, far) + PowerCircuit.actualW(level, far.above());
        return Component.translatable("status.veilmatics.line_winding." + (run.bus() == Bus.PARALLEL ? "assist" : "split"),
                run.length(), EngineeringUnits.power(drop ? remote : own), EngineeringUnits.power(drop ? own : remote),
                EngineeringUnits.power(SpanLoss.combinedW(run.length())));
    }
}
