package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A passive draught canopy over one physical roller, not another ticking
/// machine. The open sides let the ribbon through and a clear top vents heat.
public final class CoolingHoodBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static final VoxelShape SHELL = Shapes.or(box(1,0,1,15,3.5,15),
            box(2.5,3.5,2.5,13.5,6,13.5),box(4,6,4,12,10,12));
    public CoolingHoodBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(OPEN,true));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,OPEN);
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        return SHELL;
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).getBlock() instanceof AnnealingRollBlock;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        var pos = c.getClickedPos();
        var roll = c.getLevel().getBlockState(pos.below());
        if (!(roll.getBlock() instanceof AnnealingRollBlock)) return null;
        return defaultBlockState().setValue(FACING,roll.getValue(AnnealingRollBlock.FACING))
                .setValue(OPEN,DraughtDuctBlock.vents(c.getLevel(),pos));
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,
                                               Direction side,BlockPos other,BlockState neighbor,RandomSource random) {
        if (side==Direction.DOWN) {
            if (!(neighbor.getBlock() instanceof AnnealingRollBlock)) return Blocks.AIR.defaultBlockState();
            return state.setValue(FACING,neighbor.getValue(AnnealingRollBlock.FACING));
        }
        return side==Direction.UP ? state.setValue(OPEN,neighbor.isAir() || neighbor.getBlock() instanceof DraughtDuctBlock
                && DraughtDuctBlock.vents(level,pos)) : state;
    }
    @Override protected BlockState rotate(BlockState s,Rotation r) { return s.setValue(FACING,r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s,Mirror m) { return s.setValue(FACING,m.mirror(s.getValue(FACING))); }
}
