package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import org.jspecify.annotations.Nullable;
/// Trace only actual stock rollers into their own facing chuck. An upper inlet can
/// drop one level only at a deployed chute. No broad search or nearest-machine guess.
final class BarRackCall{
    record Run(BlockPos seat,VoxelPlant.Snapshot shape,List<BarFeedTray> pockets){}
    static boolean port(BarFeedTray tray,Direction into){
        var st=tray.getBlockState();return st.is(BAR_FEED_CRADLE.get())&&st.getValue(BarFeedCradle.FACING)==into||BarTurnRack.inlet(st,into);
    }
    static boolean accept(BarFeedTray t,Direction into,ItemStack stack,boolean commit){
        if(!port(t,into)||stack.getCount()!=1||!t.canPlaceItem(0,stack))return false;
        if(commit&&t.getLevel() instanceof ServerLevel level)t.admit(level,stack,into);return true;
    }
    static @Nullable Run follow(ServerLevel l,BarFeedTray inlet){
        var p=inlet.getBlockPos();var s=VoxelPlant.read(l,p);if(!s.formed()||s.core()==null||l.hasNeighborSignal(s.core()))return null;
        var d=inlet.getBlockState().getValue(BarFeedCradle.FACING);var pockets=new ArrayList<BarFeedTray>();var visited=new HashSet<BlockPos>();
        for(int i=0;i<32;i++){
            var node=s.parts().get(p);if(!visited.add(p)||node==null||!(TransportBlockEntity.present(l,p) instanceof BarFeedTray tray))return null;
            if(node.state().is(BAR_TURN_RACK.get())){if(!p.equals(inlet.getBlockPos())&&!BarTurnRack.orderedApproach(l,p,node.state(),d,s))return null;d=node.state().getValue(BarFeedCradle.FACING);}
            else if(node.state().getValue(BarFeedCradle.FACING)!=d)return null;
            pockets.add(tray);BlockPos next=p.relative(d);Direction step=d;
            if(node.state().is(BAR_FEED_SLIDE.get())){
                if(!BarDropSlide.fit(l,p,tray.getBlockState(),s))return null;
            }else if(!node.state().is(BAR_TURN_RACK.get())&&TransportBlockEntity.present(l,p.below()) instanceof BarFeedTray ramp &&ramp.getBlockState().is(BAR_FEED_SLIDE.get())&&BarDropSlide.fit(l,ramp.getBlockPos(),ramp.getBlockState(),s)){
                next=p.below();step=Direction.DOWN;
            }
            var n=s.parts().get(next);if(n==null||node.exposed(step)||n.exposed(step.getOpposite()))return null;
            if(step==d&&n.state().is(TURNING_HEADSTOCK.get())&&n.state().getValue(TurningHeadstock.FACING)==d)return new Run(next,s,List.copyOf(pockets));
            p=next;
        }return null;
    }
    private BarRackCall(){}
}
