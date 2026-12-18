package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Compact rotatable sections of two actually joinable stockyard layouts.
/// Above: a T sorts copper and sand. Below: the draw grate discharges through
/// the physical elbow without reaching across the yard into other stock.
final class StockyardSection {
    record Cell(BlockPos p,BlockState state){}
    private final List<Cell> assembly;private final boolean buried;
    private final BlockPos a,b;private final List<BlockPos> lineA,lineB;
    private final BlockState[] copper=new BlockState[17],sand=new BlockState[17];
    StockyardSection(boolean buried){
        this.buried=buried;var m=new LinkedHashMap<BlockPos,BlockState>();
        var p=BlockPos.ZERO;
        if(buried){
            // Move the head up one and leave the process floor exposed at the
            // cut side. All the material in this drawing is above the real grate.
            a=p;b=p.east();put(m,p,STOCKYARD_DRAW_GRATE.get());put(m,b,STOCKYARD_APRON.get());
            put(m,p.west(),PLANT_FRAME.get());face(m,p.west().above(),AGGREGATE_STACKER.get(),WEST);
            var below=p.below();var elbow=below.east();var end=elbow.south();
            for(var pos:List.of(below,elbow,end))put(m,pos,STOCKYARD_STACKWAY.get());
            face(m,end.south(),TOE_RECLAIMER.get(),SOUTH);
            lineA=List.of(a.above(),a,below,elbow,end,end.south());lineB=List.of();
        }else{
            // The closed ground sill bears weight but does not move stock.
            var core=p.above(2);a=p.east().north();b=p.east(3);
            for(int x=0;x<=3;x++)put(m,p.east(x).below(),PLANT_FRAME.get());
            for(int i=0;i<2;i++)put(m,p.above(i),PLANT_FRAME.get());
            put(m,a.below(),PLANT_FRAME.get());put(m,a,STOCKYARD_APRON.get());put(m,b,STOCKYARD_APRON.get());
            var toe=b.east();put(m,toe,PLANT_FRAME.get());face(m,toe.above(),TOE_RECLAIMER.get(),EAST);
            face(m,core,AGGREGATE_STACKER.get(),WEST);var joint=core.east();put(m,joint,STOCKYARD_STACKWAY.get());put(m,joint.east(),STOCKYARD_STACKWAY.get());
            m.put(a.above(2),STOCKYARD_TRIPPER.get().defaultBlockState().setValue(YardStackway.Spout.SAMPLE,Stockyard.Grain.CRUSHED_COPPER.ordinal()+1));
            m.put(b.above(2),STOCKYARD_TRIPPER.get().defaultBlockState().setValue(YardStackway.Spout.SAMPLE,Stockyard.Grain.SAND.ordinal()+1));
            lineA=List.of(core,joint,a.above(2),a.above());lineB=List.of(core,joint,joint.east(),b.above(2),b.above());
        }
        var baked=new ArrayList<Cell>();for(var e:m.entrySet()){var st=e.getValue().setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())st=st.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),VoxelPlantBlock.structuralJoint(st,d,m.get(e.getKey().relative(d))));
            baked.add(new Cell(e.getKey(),((VoxelPlantBlock)st.getBlock()).formSurface(st,e.getKey(),m::get)));}
        assembly=List.copyOf(baked);
        for(int i=1;i<=16;i++){copper[i]=heap(Stockyard.Grain.CRUSHED_COPPER,i);sand[i]=heap(Stockyard.Grain.SAND,i);}
    }
    static void put(Map<BlockPos,BlockState> m,BlockPos p,Block b){m.put(p,b.defaultBlockState());}
    static void face(Map<BlockPos,BlockState> m,BlockPos p,Block b,Direction d){m.put(p,b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,d));}
    static BlockState heap(Stockyard.Grain g,int k){return AGGREGATE_HEAP.get().defaultBlockState().setValue(Stockyard.Heap.GRAIN,g).setValue(Stockyard.Heap.LAY,k);}
    void show(BenchRenderer.Canvas c,float time){
        int t=Math.floorMod((int)time,100);var path=buried||t<50?lineA:lineB;double phase=(t%50)/50.;
        for(var x:assembly){var s=x.state();if(s.getBlock() instanceof YardStackway.Spout && phase>.7 && (t<50?a:b).above(2).equals(x.p()))s=s.setValue(YardStackway.Spout.OPEN,true);draw(c,s,x.p().getX(),x.p().getY(),x.p().getZ(),1);}
        int units=buried?4-Math.min(3,t/24):2+(t>=45?1:0);
        draw(c,copper[units],a.getX(),a.getY()+1,a.getZ(),1);if(!buried)draw(c,sand[2+(t>=90?1:0)],b.getX(),b.getY()+1,b.getZ(),1);
        double along=phase*(path.size()-1);int i=Math.min(path.size()-2,(int)along);var u=path.get(i);var v=path.get(i+1);double f=along-i, height=buried?.17:.35;
        // A single moving sample marks the route in the manual; world stock
        // and industrial payment are still governed by the real process.
        draw(c,buried||t<50?copper[16]:sand[16],u.getX()+(v.getX()-u.getX())*f,u.getY()+(v.getY()-u.getY())*f+height,u.getZ()+(v.getZ()-u.getZ())*f,.24);
    }
    void draw(BenchRenderer.Canvas c,BlockState s,double x,double y,double z,double edge){c.block(s,(buried?.5:1.8)-x,y-(buried?.1:.7),.5-z,edge);}
}
