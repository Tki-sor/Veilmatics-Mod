package io.github.tki_sor.veilmatics.server;

import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;

public final class PortalPressChunkGateTest {
    public static void main(String[] args){
        var left=new BlockPos(-17,63,31);var far=new BlockPos(1,63,31);
        var crown=IntStream.rangeClosed(left.getX(),far.getX()).mapToObj(x->new BlockPos(x,63,31)).toList();
        var bed=crown.stream().map(part->part.below(5)).toList();
        var anchor=left.east(12);var ram=anchor.below();var die=ram.below(3);
        var station=new PressHallPlan.Bay(die,ram,left,far,3,null);
        var gate=new PortalPressChunkGate(new PortalPressPlan.Bridge(anchor,Direction.NORTH,left,far,
            left.below(5),far.below(5),crown,bed,List.of(station),List.of()));
        var real=new HashSet<ChunkPos>();
        require(gate.active(part->{require(real.add(ChunkPos.containing(part)),"Repeat query for same occupied chunk");return true;}),
            "All physical positions active");
        require(real.equals(java.util.Set.of(new ChunkPos(-2,1),new ChunkPos(-1,1),new ChunkPos(0,1))),
            "Verify true three chunks across signed coordinates and omit untouched side yard");
        require(!gate.active(part->part.getX()<0),"Inactive far bearing stops a cross-chunk stroke");
        require(!gate.active(part->ChunkPos.containing(part).x()!=-1),"Inactive real crown between two active bearings stops stroke");
        require(gate.active(part->part.getZ()<32),"An inactive empty corner cannot block the physical bridge");

        var cycle=new PortalPressCycle();
        int[] bought={0};PortalPressCycle.Drive drive=new PortalPressCycle.Drive(){
            public boolean connected(){return true;}
            public boolean buy(long token,int need){bought[0]+=need;return true;}
        };
        require(cycle.begin(8,List.of(new PortalPressCycle.Die(die,PressDieWork.FLAT,PressDieWork.FLAT.workJ(3)))),"Real tool fits");
        cycle.tick(1,true,true,(next,after)->true,drive);
        cycle.tick(2,true,true,(next,after)->true,drive);
        var paid=cycle.pose();int prior=bought[0];
        require(paid.elapsed()==1&&prior>0&&cycle.holdOffline(3),"Loaded stroke has an actual paid partial interval to hold");
        require(!cycle.holdOffline(16)&&cycle.pose().token()==paid.token()&&cycle.pose().elapsed()==paid.elapsed()
            &&cycle.pose().workAfter()==paid.workAfter()&&bought[0]==prior&&cycle.pose().phase()==PortalPressCycle.Phase.OFFLINE,
            "No paid stroke advances, is resampled, or gets billed while the real section is inactive");
        require(cycle.pose().progress(16)==cycle.pose().progress(3),"Unloading folds no wall-time into actual animation");
        cycle.tick(17,true,true,(next,after)->true,drive);
        require(cycle.pose().elapsed()==2&&cycle.pose().token()==8&&bought[0]==prior,
            "The same paid slice resumes one real operating tick at a time");
        System.out.println("PORTAL_ACTIVE_CHUNKS physical_chunks=3 missing_support_freezes=true empty_side_free=true no_repurchase=true");
    }
    private static void require(boolean pass,String detail){if(!pass)throw new AssertionError(detail);}
}
