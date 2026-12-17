package io.github.tki_sor.veilmatics.server;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A keyed shaft socket bolted directly behind a mine collar. Its orientation
/// identifies a real drive shaft; a decorative structural frame carries no work.
public final class PitCapstan extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty DRIVING=BooleanProperty.create("driving");
    private static final java.util.Map<Direction,VoxelShape> SHAPE=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,2,15,3,15),box(2,3,5,14,12,13),box(5,5,0,11,10,7),box(5,4,11,11,12,16)));
    public PitCapstan(Properties p){super(p,PitWorks.FAMILY,"drive_bearing",false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH).setValue(DRIVING,false));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPE.get(s.getValue(FACE));}
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){return defaultBlockState().setValue(FACE,ctx.getHorizontalDirection().getOpposite());}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE,DRIVING);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return a.getValue(FACE)!=b.getValue(FACE);}
    @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(DRIVING,false);}
    @Override protected boolean observesPlant(){return true;}
    @Override protected void plantChanged(ServerLevel l,BlockPos at,VoxelPlant.Snapshot s){
        var state=l.getBlockState(at);if(state.is(this)&&state.getValue(DRIVING)&&PitWorks.coupled(l,s,at)==null)l.setBlock(at,state.setValue(DRIVING,false),Block.UPDATE_CLIENTS);
    }
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable("status.veilmatics.pit.capstan"));}
    @Override public Component readStatus(ServerLevel l,BlockPos at,BlockState b){
        var body=VoxelPlant.read(l,at);if(!body.formed())return body.message();
        var shaft=PitWorks.coupled(l,body,at);if(shaft==null)return Component.translatable("status.veilmatics.pit.capstan_fit");
        int top=shaft.tips().stream().mapToInt(shaft::travel).max().orElse(0);
        var d=b.getValue(FACE);
        var drive=MechanicalPressBlock.gearFeed(l,at,d,Math.clamp(top,2,5),MechanicalPressBlock.DriveIntent.PREVIEW);
        var key=drive.running()?"ready":drive==MechanicalPressBlock.Drive.CRANK_STANDBY?"torque":"supply";
        return Component.translatable("status.veilmatics.pit.capstan_"+key,top);
    }
    static int pull(ServerLevel level,VoxelPlant.Snapshot shape,PitWorks.Shaft shaft,BlockPos tip,int unpaid,Set<BlockPos> live){
        if(unpaid<=0)return 0;
        int torque=Math.clamp(shaft.travel(tip),2,5);
        int teeth=Math.min(torque,(unpaid+199)/200);
        for(var seat:shaft.drives()){
            if(SignalLanes.held(level,seat))continue;
            var d=shape.parts().get(seat).state().getValue(FACE);
            // Last short stroke pays only its unfinished travel, not a second full-load launch.
            if(MechanicalPressBlock.gearFeed(level,seat,d,teeth,MechanicalPressBlock.DriveIntent.RUN).running()){live.add(seat);return teeth*200;}
        }
        return 0;
    }
}
