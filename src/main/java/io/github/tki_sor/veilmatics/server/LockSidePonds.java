package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// A side pound is another real, separately formed vessel at an intermediate
/// elevation. Only gravity crosses the gate. A receipt into a virtual buffer, a
/// pressure pump, or a bucket placed against the wall cannot stand in for it.
final class LockSidePonds {
    static final int NO_PORT=-1;
    record Passage(int mb,int port){static final Passage NONE=new Passage(0,NO_PORT);}
    static Passage exchange(ServerLevel level,List<LockCourses.Face> gates,int base,int area,int wet,int max,boolean draw,boolean commit){
        if(max<=0||area<=0)return Passage.NONE;
        int well16=surface16(base,area,wet);
        for(int step=0;step<gates.size();step++){
            int i=draw?step:gates.size()-1-step;var gate=gates.get(i);
            if(level.hasNeighborSignal(gate.block()))continue; // a real shut gate
            var tap=WaterworksEntity.tap(level,gate.outside(),gate.out().getOpposite());
            if(tap==null||tap.out()!=draw)continue;
            var store=tap.owner();var courses=store.rack.courses();int theirs=store.volume();
            int pond16=courses.surface16(theirs),lip=gate.block().getY()*16+8;
            if(draw ? well16>=Math.min(lip,pond16)||pond16<=lip : well16<=Math.max(lip,pond16))continue;
            int hi=Math.min(max,draw?tap.available():tap.room()),lo=0;
            // Do not move more than a communicating pair of free surfaces can
            // physically exchange. Never push a receiving tower above the lock.
            while(lo<hi){int m=lo+((hi-lo+1)>>>1);
                int candidate=wet+(draw?m:-m),other=theirs+(draw?-m:m);
                int a=surface16(base,area,candidate),b=courses.surface16(other);
                // The receiving surface is rounded upward and the donating
                // one downward: 16-pixel sight markings never generate head.
                if(draw&&(long)candidate*16%(area*LockCourses.MB)!=0)a++;
                if(!draw&&courses.below16(b)<other)b++;
                if(draw ? a<=Math.min(lip,b) && b>=lip : a>=Math.max(lip,b))lo=m;else hi=m-1;
            }
            if(lo==0)continue;
            try(var tx=Transaction.openRoot()){
                var fluid=FluidResource.of(Fluids.WATER);int n=draw?tap.extract(0,fluid,lo,tx):tap.insert(0,fluid,lo,tx);
                if(n>0){if(commit)tx.commit();return new Passage(n,i);}
            }
        }
        return Passage.NONE;
    }
    private static int surface16(int base,int area,int wet){return base*16+(int)((long)wet*16/(area*LockCourses.MB));}
    private LockSidePonds(){}
}
