package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// The actual two-level game layout, shown in section. The eight-unit lip
/// keeps its upper reserve while a single surplus unit moves to the lower bed.
final class TerracedYardSection {
    private record Cell(BlockPos p, BlockState state){}
    private final List<Cell> rig;
    private final BlockPos high=BlockPos.ZERO, lip=high.east().above(), low=high.east(2).below(2);
    private final BlockState[] gravel=new BlockState[17];
    TerracedYardSection(){
        var m=new LinkedHashMap<BlockPos,BlockState>();
        StockyardSection.put(m,high,STOCKYARD_APRON.get()); StockyardSection.put(m,low,STOCKYARD_APRON.get());
        for(var d:List.of(NORTH,SOUTH,WEST)){
            StockyardSection.put(m,high.relative(d),PLANT_FRAME.get());StockyardSection.put(m,high.relative(d).above(),STOCKYARD_REVETMENT.get());
        }
        for(int y=0;y<=2;y++)StockyardSection.put(m,high.east().below(y),PLANT_FRAME.get());
        StockyardSection.face(m,high.west().above(2),AGGREGATE_STACKER.get(),WEST);
        StockyardSection.face(m,lip,STOCKYARD_SPILLWAY.get(),EAST);
        StockyardSection.put(m,low.east(),PLANT_FRAME.get());StockyardSection.face(m,low.east().above(),TOE_RECLAIMER.get(),EAST);
        var cells=new ArrayList<Cell>();
        for(var e:m.entrySet()){
            var s=e.getValue().setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values()) s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),VoxelPlantBlock.structuralJoint(s,d,m.get(e.getKey().relative(d))));
            cells.add(new Cell(e.getKey(),((VoxelPlantBlock)s.getBlock()).formSurface(s,e.getKey(),m::get)));
        }
        rig=List.copyOf(cells);
        for(int h=1;h<=16;h++)gravel[h]=StockyardSection.heap(Stockyard.Grain.GRAVEL,h);
    }
    void show(BenchRenderer.Canvas c,float time){
        double tick=((time%96)+96)%96;
        for(var x:rig){
            var s=x.state();if(x.p().equals(lip))s=s.setValue(YardCascade.CLOSED,tick<22);
            block(c,s,x.p().getX(),x.p().getY(),x.p().getZ(),1);
        }
        block(c,gravel[tick<29?9:8],0,1,0,1); block(c,gravel[tick<66?2:3],2,-1,0,1);
        if(tick>=29&&tick<66){
            double f=(tick-29)/37, x=.32+Math.min(1.0,f/.55)*1.69;
            double y=f<.55?1.48-.24*(f/.55):1.24-1.99*Math.pow((f-.55)/.45,2);
            block(c,gravel[16],x,y,0,.18);
        }
    }
    private static void block(BenchRenderer.Canvas c,BlockState s,double x,double y,double z,double size){c.block(s,1.15-x,y+.06,.12-z,size);}
}
