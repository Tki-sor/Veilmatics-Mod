package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.EtchGantryPlan;
import io.github.tki_sor.veilmatics.server.EtchGantryClearance;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/// One fitted route in the industrial handbook. Sample the actual rail corners
/// in order, including the empty return trip. Never connect two ports directly
/// by drawing a diagonal through a machine. No preview drives a world machine.
final class EtchLiftSample {
    record Step(Vec3 from,Vec3 to,int cargo,int end){}
    record State(Vec3 from,Vec3 to,Vec3 position,int cargo){}
    final List<Step> strokes=new ArrayList<>();
    final BlockPos bath;
    private Vec3 last;
    private int length;
    private final int unloaded,etchStart,etchEnd;
    EtchLiftSample(EtchGantryPlan.Route route){
        bath=route.bath();
        var atFeed=EtchGantryPlan.railCenter(route.intake().above());
        var atBath=EtchGantryPlan.railCenter(bath.above());
        var atGate=EtchGantryPlan.railCenter(route.output().above());
        var pickup=EtchGantryClearance.pickup(route.intake());
        var dip=EtchGantryPlan.dipPoint(bath);
        var release=EtchGantryClearance.release(route.output());
        last=atFeed;
        add(pickup,0,5);add(pickup,1,4);add(atFeed,1,5);
        along(route.inward(),1);add(dip,1,6);etchStart=length;add(dip,1,14);etchEnd=length;
        add(dip,2,3);add(atBath,2,6);add(atBath,2,6);
        along(route.outward(),2);add(release,2,5);unloaded=length;add(release,0,3);
        add(atGate,0,5);along(route.outward().reversed(),0);along(route.inward().reversed(),0);add(atFeed,0,5);
    }
    private void along(List<BlockPos> path,int cargo){
        for(int i=1;i<path.size();i++)add(EtchGantryPlan.railCenter(path.get(i)),cargo,5);
    }
    private void add(Vec3 next,int cargo,int dt){length+=dt;strokes.add(new Step(last,next,cargo,length));last=next;}
    int sideChute(float phase){
        float t=Math.clamp(phase,0,.999999f)*length-unloaded;
        return t<0||t>=14?-1:t<7?0:1;
    }
    /// This time belongs to the dry branch only, after the two chute transits.
    float pressTime(float phase){
        float t=(Math.clamp(phase,0,.999999f)*length-unloaded-14)/16f;
        return t<0||t>=1?-1:t;
    }
    int stroke(float phase){
        float time=Math.clamp(phase,0,.999999f)*length;
        return time<etchStart||time>etchEnd?0:Math.clamp(1+(int)((time-etchStart)*4/(etchEnd-etchStart)),1,4);
    }
    float exportBelt(float phase){
        float t=Math.clamp(phase,0,.999999f)*length-unloaded-7;
        return t<0||t>=18?-1:t/12;
    }
    State at(float phase){
        float time=Math.clamp(phase,0,.999999f)*length;int before=0;
        for(var step:strokes){
            if(time<step.end()){
                float t=(time-before)/(step.end()-before);
                return new State(step.from(),step.to(),step.from().lerp(step.to(),t),step.cargo());
            }
            before=step.end();
        }
        var end=strokes.getLast();return new State(end.from(),end.to(),end.to(),end.cargo());
    }
}
