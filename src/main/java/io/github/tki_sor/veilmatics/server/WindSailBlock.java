package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Each physical tile is the anchoring seat for exactly one rotating piece of
/// cloth or louvred foil. Removing a tile edits the rotor, not a detached copy.
public final class WindSailBlock extends VoxelPlantBlock {
    final boolean metal,trim;
    private static final java.util.Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
            box(6,0,8,10,16,11),box(0,6,8,16,10,11),box(5,5,6,11,11,13)));
    public WindSailBlock(Properties p,boolean metal){this(p,metal,false);}
    public WindSailBlock(Properties p,boolean metal,boolean trim){super(p,"wind",trim?"trim_weight":metal?"metal_sail":"cloth_sail",false);this.trim=trim;this.metal=metal;registerDefaultState(defaultBlockState().setValue(RidgeTurbineBlock.FACING,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(RidgeTurbineBlock.FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var pos=c.getClickedPos();var l=c.getLevel();var fallback=c.getHorizontalDirection().getOpposite();var facing=RidgeTurbineBlock.FACING;
        for(var side:Direction.values()){
            var next=l.getBlockState(pos.relative(side));
            if(next.getBlock() instanceof WindSailBlock||next.getBlock() instanceof SailBearingBlock){
                var dir=next.getValue(facing);if(dir.getAxis()!=side.getAxis())return defaultBlockState().setValue(facing,dir);
            }
        }
        return defaultBlockState().setValue(facing,fallback);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPES.get(s.getValue(RidgeTurbineBlock.FACING));}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(RidgeTurbineBlock.FACING,r.rotate(s.getValue(RidgeTurbineBlock.FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(RidgeTurbineBlock.FACING,m.mirror(s.getValue(RidgeTurbineBlock.FACING)));}
}
