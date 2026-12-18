package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PressHallPart extends VoxelPlantBlock {
    private static final VoxelShape POST=Shapes.or(box(2,0,2,14,1.8,14),box(4,1.8,4,12,16,12));
    private static final VoxelShape RAM=Shapes.or(box(2,12,2,14,16,14),box(4.3,2,4.3,11.7,12,11.7),box(5.5,0,5.5,10.5,2,10.5));
    private static final VoxelShape NODE=box(4.25,6,4.25,11.75,14,11.75);
    private static final VoxelShape N=box(4.25,6,0,11.75,14,8),S=box(4.25,6,8,11.75,14,16);
    private static final VoxelShape W=box(0,6,4.25,8,14,11.75),E=box(8,6,4.25,16,14,11.75);
    private static final VoxelShape[] SPANS=new VoxelShape[16];
    static{for(int k=0;k<SPANS.length;k++){
        var v=NODE;if((k&1)!=0)v=Shapes.or(v,N);if((k&2)!=0)v=Shapes.or(v,E);
        if((k&4)!=0)v=Shapes.or(v,S);if((k&8)!=0)v=Shapes.or(v,W);SPANS[k]=v.optimize();
    }}
    private PressHallPart(Properties props,String role){
        super(props,PressHallPlan.FAMILY,role,false);
        registerDefaultState(defaultBlockState().setValue(PortalPressSkin.PORTAL,PortalPressSkin.Contour.RAW));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(PortalPressSkin.PORTAL);
    }
    @Override protected boolean shapeChanged(BlockState old,BlockState next){
        var raw=PortalPressSkin.Contour.RAW;
        return super.shapeChanged(old.setValue(PortalPressSkin.PORTAL,raw),next.setValue(PortalPressSkin.PORTAL,raw));
    }
    @Override protected BlockState planState(BlockState live){
        return super.planState(live.setValue(PortalPressSkin.PORTAL,PortalPressSkin.Contour.RAW));
    }
    @Override protected BlockState rotate(BlockState state,Rotation spin){
        return super.rotate(state.setValue(PortalPressSkin.PORTAL,PortalPressSkin.Contour.RAW),spin);
    }
    @Override protected BlockState mirror(BlockState state,Mirror mirror){
        return super.mirror(state.setValue(PortalPressSkin.PORTAL,PortalPressSkin.Contour.RAW),mirror);
    }
    @Override public BlockState formSurface(BlockState state,BlockPos pos,
                                            java.util.function.Function<BlockPos,@Nullable BlockState> neighbors){
        return state.getValue(FORMED)?state:state.setValue(PortalPressSkin.PORTAL,PortalPressSkin.Contour.RAW);
    }
    static void skinPortal(ServerLevel level,VoxelPlant.Snapshot body,PortalPressPlan accepted){
        PortalPressSkin.apply(level,body,accepted);
    }
    static VoxelShape portalCrown(Direction front){return PortalPressSkin.link(front);}
    public static PressHallPart column(Properties p){return new PressHallPart(p,PressHallPlan.COLUMN);}
    public static PressHallPart beam(Properties p){return new PressHallPart(p,PressHallPlan.BEAM);}
    public static PressHallPart ram(Properties p){return new PressHallPart(p,PressHallPlan.RAM);}
    @Override public Component readStatus(ServerLevel level,BlockPos p,BlockState state) {
        return PressHallPlan.COLUMN.equals(role())?PressTowerStatus.foot(level,p):super.readStatus(level,p,state);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        var stock=switch(role()){
            case PressHallPlan.COLUMN->POST;
            case PressHallPlan.RAM->RAM;
            default->SPANS[(joined(s,Direction.NORTH)?1:0)|(joined(s,Direction.EAST)?2:0)|
                    (joined(s,Direction.SOUTH)?4:0)|(joined(s,Direction.WEST)?8:0)];
        };
        return s.getValue(FORMED)?PortalPressSkin.shape(s.getValue(PortalPressSkin.PORTAL),stock):stock;
    }
}
