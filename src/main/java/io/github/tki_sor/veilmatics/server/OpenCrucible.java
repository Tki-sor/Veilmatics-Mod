package io.github.tki_sor.veilmatics.server;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jspecify.annotations.Nullable;

/// Adjoining hearth vessels share refractory walls. The shape is baked when
/// the structure changes, never by scanning around a rendered or ticking bath.
public final class OpenCrucible extends VoxelPlantBlock {
    public static final IntegerProperty SEAMS=IntegerProperty.create("hearth_join",0,15);
    public OpenCrucible(Properties p){super(p,"foundry","crucible",false);}
    public static int bit(Direction side){
        return switch(side){case NORTH->1;case EAST->2;case SOUTH->4;case WEST->8;default->0;};
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(SEAMS);
    }
    @Override public BlockState formSurface(BlockState state,BlockPos pos,Function<BlockPos,@Nullable BlockState> neighbors){
        int m=0;
        if(state.getValue(FORMED)) for(var d:Direction.Plane.HORIZONTAL){
            var n=neighbors.apply(pos.relative(d));if(n!=null&&n.getBlock()==this)m|=bit(d);
        }
        return state.setValue(SEAMS,m);
    }
    private static final net.minecraft.world.phys.shapes.VoxelShape[] BOWLS=new net.minecraft.world.phys.shapes.VoxelShape[16];
    static {
        for(int mask=0;mask<16;mask++){
            var bowl=box(0,0,0,16,6.8,16);
            for(var d:Direction.Plane.HORIZONTAL){
                boolean open=(mask&bit(d))!=0;
                double w=open?.38:2.6, y=open?7.85:12.55;
                var lip=switch(d){
                    case NORTH->box(0,6.8,0,16,y,w); case EAST->box(16-w,6.8,0,16,y,16);
                    case SOUTH->box(0,6.8,16-w,16,y,16); default->box(0,6.8,0,w,y,16);
                };
                bowl=net.minecraft.world.phys.shapes.Shapes.or(bowl,lip);
            }
            BOWLS[mask]=bowl.optimize();
        }
    }
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,net.minecraft.world.level.BlockGetter world,BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context){
        return state.getValue(FORMED)?BOWLS[state.getValue(SEAMS)]:box(1.55,.75,1.55,14.45,11.7,14.45);
    }
    @Override protected boolean shapeChanged(BlockState old,BlockState next){return false;}
    @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(SEAMS,0);}
    private int turn(int mask,Function<Direction,Direction> rot){
        int out=0;for(var d:Direction.Plane.HORIZONTAL)if((mask&bit(d))!=0)out|=bit(rot.apply(d));return out;
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(SEAMS,turn(s.getValue(SEAMS),r::rotate));}
    @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(SEAMS,turn(s.getValue(SEAMS),r::mirror));}
}
