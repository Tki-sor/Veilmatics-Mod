package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.InertiaRotor;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

final class InertiaPlant {
    static InertiaRotor survey(VoxelPlant.Snapshot s){
        var at=s.core();if(at==null)return InertiaRotor.EMPTY;
        int high=0,bad=0,n=0;int[] words=new int[s.parts().size()];
        while(high<InertiaRotor.DECKS && s.parts().get(at.above(high+1)) instanceof VoxelPlant.Part shaft && shaft.role().equals("axle"))high++;
        for(var p:s.parts().values()){
            var d=p.pos().subtract(at);int x=d.getX(),y=d.getY(),z=d.getZ();
            if(p.role().equals("axle")&&(x!=0||z!=0||y<1||y>high))bad=InertiaRotor.AXLE;
            if(!p.role().equals("rim")&&!p.role().equals("spoke"))continue;
            if(Math.abs(x)>4||Math.abs(z)>4||y<1||y>InertiaRotor.DECKS){bad=InertiaRotor.OVERSIZE;continue;}
            words[n++]=InertiaRotor.cell(x,y,z,p.role().equals("rim")?InertiaRotor.RIM:InertiaRotor.SPOKE);
        }
        return InertiaRotor.build(Arrays.copyOf(words,n),high,bad);
    }
    static @Nullable KineticStore get(ServerLevel l,BlockPos p){
        var s=VoxelPlant.read(l,p);if(!s.formed()||s.core()==null||!"flywheel".equals(s.family()))return null;
        if(!(TransportBlockEntity.present(l,s.core()) instanceof KineticStore e)||e.isRemoved())return null;
        if(e.survey!=s)e.formed(l,s);return e;
    }
    private InertiaPlant(){}
}
