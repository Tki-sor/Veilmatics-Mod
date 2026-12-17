package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Recover each drop only after delivery to its real tail. A second, lower dam
/// can use the next drop, never the head that the first machine already used.
final class DamRunner {
    private record Connection(BlockPos gate,boolean shut){}
    private static @Nullable Connection connection(ServerLevel l,BlockPos pos,Direction feed){
        var at=pos.relative(feed);var first=PowerCableBlock.loaded(l,at);
        if(first==null)return null;
        if(first.getBlock() instanceof DamPlant.Gate&&first.getValue(DamPlant.Gate.FACING)==feed.getOpposite())return new Connection(at,false);
        if(!(first.getBlock() instanceof PenstockBlock)||feed==Direction.DOWN)return null;
        boolean shut=false;
        for(int i=0;i<PenstockBlock.LIMIT;i++,at=at.above()){
            var s=PowerCableBlock.loaded(l,at);if(s==null||!(s.getBlock() instanceof PenstockBlock))return null;
            shut|=PenstockBlock.closed(s);
            BlockPos gate=null;
            for(var side:Direction.Plane.HORIZONTAL){var q=at.relative(side);var g=PowerCableBlock.loaded(l,q);
                if(g==null)return null;
                if(g.getBlock() instanceof DamPlant.Gate&&g.getValue(DamPlant.Gate.FACING)==side.getOpposite()){
                    if(gate!=null)return new Connection(gate,true);
                    gate=q;
                }
            }
            if(gate!=null)return new Connection(gate,shut);
        }
        return null;
    }
    static HeadRunnerBlock.@Nullable Stage feed(ServerLevel l,BlockPos pos,BlockState rotor,Direction from,Direction to,HeadRunnerBlock.Spindle spindle){
        var contact=connection(l,pos,from);if(contact==null)return null;
        var inlet=contact.gate;var state=PowerCableBlock.loaded(l,inlet);if(state==null||contact.shut)return HeadRunnerBlock.Stage.HOLD;
        var stage=state.getValue(DamPlant.Gate.OPENING);if(stage==0||l.hasNeighborSignal(inlet))return HeadRunnerBlock.Stage.HOLD;
        var shape=VoxelPlant.read(l,inlet);
        if(!shape.formed()||!shape.parts().get(inlet).exposed(state.getValue(DamPlant.Gate.FACING))||!(l.getBlockEntity(inlet) instanceof ReservoirEntity reservoir))return HeadRunnerBlock.Stage.SEAT;
        var chart=reservoir.chart(l,shape);if(!chart.certain())return HeadRunnerBlock.Stage.SEAT;
        int before=reservoir.volume();int limit=Math.min(stage*96,before-chart.floorAt(inlet.getY()));
        spindle.sourceMb=before;spindle.reserveMb=chart.floorAt(inlet.getY());
        if(limit<=0)return HeadRunnerBlock.Stage.EMPTY;
        var line=FluidLine.fromPump(l,pos.relative(to),to.getOpposite());
        if(line.exhausted())return HeadRunnerBlock.Stage.RANGE;
        if(line.machines()==0)return HeadRunnerBlock.Stage.OUTLET;
        if(line.room()==0)return HeadRunnerBlock.Stage.FULL;
        limit=Math.min(limit,line.room());int tail=line.receivingHead16(pos,inlet,limit,true);
        if(tail==Integer.MAX_VALUE)return HeadRunnerBlock.Stage.LOOP;
        // With a surveyed source, height is not the cylindrical pressure-tank
        // lookup. Check the lowest head within this stroke, never over-credit.
        int floor=tail;
        int step=Math.clamp((long)Math.floor((chart.surfaceY(before-limit)*16-floor)/4),0,HeadDrop.MAX_STEPS);
        spindle.delta16=(int)Math.floor(16*chart.surfaceY(before))-floor;
        if(step<=0)return HeadRunnerBlock.Stage.CREST;
        int n=reservoir.pass(line,limit);if(n<=0)return HeadRunnerBlock.Stage.IDLE;
        spindle.sourceMb-=n;return spindle.record(new HeadDrop.Stroke(n,n*step,step),l.getGameTime());
    }
}
