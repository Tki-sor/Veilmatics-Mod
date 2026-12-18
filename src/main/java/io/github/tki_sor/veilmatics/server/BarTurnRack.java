package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
/// A rigid billet does not bend around corners. The saddle receives the piece
/// across its spindle axis, retains it while turning and releases it lengthwise.
public final class BarTurnRack extends BarFeedCradle{
    public static final BooleanProperty TURN_LEFT=BooleanProperty.create("turn_left");
    public static final IntegerProperty INDEX=IntegerProperty.create("index",0,2);
    private static final Map<Direction,VoxelShape> OUTLINE=Shapes.rotateHorizontal(Shapes.or(
        box(1,0,1,4,8,15),box(12,0,1,15,8,15),box(3,2,6,13,5,10),
        box(5,4,5,11,11,11),box(2,10,5,14,13,11)));
    public BarTurnRack(Properties p){super(p,"bar_turn");registerDefaultState(defaultBlockState().setValue(INDEX,0).setValue(TURN_LEFT,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(INDEX,TURN_LEFT);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(INDEX,0).setValue(TURN_LEFT,false),b.setValue(INDEX,0).setValue(TURN_LEFT,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(INDEX,0).setValue(TURN_LEFT,false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return OUTLINE.get(s.getValue(FACING));}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        if(TransportBlockEntity.present(l,p) instanceof BarFeedTray tray&&!tray.isEmpty()){
            var k=st.getValue(INDEX)<2?"turning":"ready";
            return Component.translatable("status.veilmatics.bar_turn."+k,tray.getItem(0).getHoverName());
        }
        return Component.translatable("status.veilmatics.bar_turn.empty");
    }
    public static boolean fromLeft(BlockState state,Direction into){return into.getOpposite()==state.getValue(FACING).getCounterClockWise();}
    // With two physically populated approaches, only one side may be tagged
    // by the same signed work order. Manual and plain unloaded goods remain fair.
    static boolean orderedApproach(net.minecraft.server.level.ServerLevel l,BlockPos p,BlockState s,Direction into,VoxelPlant.Snapshot shape){
        if(!inlet(s,into))return false;
        if(fromLeft(s,into))return true;
        var left=s.getValue(FACING).getCounterClockWise();
        var other=shape.parts().get(p.relative(left));
        return other==null||other.exposed(left.getOpposite())||!(other.state().getBlock() instanceof BarFeedCradle)
                  ||other.state().getValue(FACING)!=left.getOpposite();
    }
    static boolean inlet(BlockState st,Direction into){return st.is(BAR_TURN_RACK.get())&&into.getAxis().isHorizontal()&&st.getValue(FACING).getAxis()!=into.getAxis();}
}
