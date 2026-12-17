package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/// Production is determined by the occupied voxels, not the volume of their bounding box.
/// Each movable chuck keeps its own funded stroke. The rest of the tool magazine may be rebuilt.
public final class FormedBoring {
    public static final int WORK_J=12000, CYCLE=120, RATE_J=WORK_J*PowerWindow.TICKS/CYCLE, BORE_J=8000;
    private static final int NO_LINING=-12;
    private record Pair(BlockPos seat,List<BlockPos> inlet,List<BlockPos> outlet) {}
    private static final class Line {
        final VoxelPlant.Snapshot shape;
        final List<Pair> pairs;
        int next;
        Line(VoxelPlant.Snapshot s){
            shape=s; var stock=new ArrayList<BlockPos>(); var tools=new ArrayList<BlockPos>();
            for(var q:s.parts().values()){
                if(ports(q).isEmpty())continue;
                if(q.role().equals("fixture")) stock.add(q.pos());
                if(q.role().equals("spindle")) tools.add(q.pos());
            }
            stock.sort(BlockPos::compareTo); tools.sort(BlockPos::compareTo);
            var plan=new ArrayList<Pair>();
            for(var bed:stock){
                if(tools.isEmpty())break;
                // Deterministic nearest matching; no particular side, layer or template required.
                var nearest=tools.stream().min(Comparator.comparingInt(bed::distManhattan)).orElseThrow();
                tools.remove(nearest);
                plan.add(new Pair(bed,ports(s.parts().get(bed)),ports(s.parts().get(nearest))));
            }
            pairs=List.copyOf(plan);
        }
        static List<BlockPos> ports(VoxelPlant.Part p){
            var sides=new ArrayList<BlockPos>();
            for(var d:Direction.values()) if(p.exposed(d)) sides.add(p.pos().relative(d));
            return List.copyOf(sides);
        }
    }
    private static final Map<ProcessBuffer,Long> LAST_STROKE=new WeakHashMap<>();
    private static final Map<ProcessBuffer,Line> LINES=new WeakHashMap<>();
    private static boolean move(Batch batch,List<BlockPos> docks,Item item,int n){
        for(var p:docks){
            var box=MechanicalPressBlock.inventory(batch.level(),p);
            if(box==null || !ComparatorOutput.canMarkChanged(batch.level(),p,box))continue;
            // A rejected dock cannot leave partial reservations in the live bill.
            var probe=new Batch(batch.level(),new ArrayList<>(batch.changes()));
            if(!probe.sharedReserve(box,p,item,n))continue;
            batch.changes().clear(); batch.changes().addAll(probe.changes());return true;
        }
        return false;
    }
    private static int bill(Batch bill,Pair pair,boolean lining){
        if(!move(bill,pair.inlet,IRON_BLANK.get(),-1))return NO_STOCK;
        if(lining && !move(bill,pair.inlet,COPPER_STRIP.get(),-1))return NO_LINING;
        return move(bill,pair.outlet,PRECISION_BEARING.get(),1)?RUNNING:JAMMED;
    }
    private static void feedback(ServerLevel l,Pair pair,int mode,int paid,int stage){
        var why=switch(mode){case NO_STOCK->FEED;case NO_LINING->REAGENT;case JAMMED->PRODUCT;case UNPOWERED->POWER;default->null;};
        ProcessBuffer.signal(l,pair.seat,mode==NO_LINING?NO_STOCK:mode,stage,false,0,paid*100/WORK_J,why);
    }
    static void stroke(ServerLevel l,BlockPos core,VoxelPlant.Snapshot s){
        var controller=ProcessBuffer.get(l,core,false);
        if(controller==null||!s.formed()||!"precision".equals(s.family()))return;
        long now=l.getGameTime();
        var last=LAST_STROKE.get(controller);
        if(last!=null && now-last<PowerWindow.TICKS)return;
        LAST_STROKE.put(controller,now);
        var line=LINES.get(controller);
        if(line==null||line.shape!=s){line=new Line(s);LINES.put(controller,line);}
        int n=line.pairs.size();if(n==0)return;
        // One drive is one network customer. Its nameplate is the sum
        // of fitted bays, never a single bay shared between all fixtures.
        // The grid still sees only the demand of real admitted work.
        int nameplate=Math.min(PowerWindow.LINE_J,n*RATE_J);
        boolean stopped=l.hasNeighborSignal(core);int first=line.next;
        line.next=(first+1)%n; // No fixed dock starves under a current-limited generator.
        for(int i=0;i<n;i++){
            var pair=line.pairs.get((first+i)%n);var bed=ProcessBuffer.get(l,pair.seat,false);
            if(bed==null)continue;
            int paid=bed.joules();int stage=paid>=BORE_J?2:1;
            if(stopped){feedback(l,pair,PAUSED,paid,stage);continue;}
            int admission=bill(new Batch(l),pair,stage==2);
            if(admission!=RUNNING){feedback(l,pair,admission,paid,stage);continue;}
            int due=Math.min(RATE_J,(stage==2?WORK_J:BORE_J)-paid);
            int add=due<=0?0:PowerCableBlock.transfer(l,core,null,due,nameplate,true);
            if(bed.isRemoved())return;
            if(add>0){paid+=add;bed.store(paid);}
            // Energy delivery can synchronously change the shape, ports, or pause signal.
            if(controller.isRemoved()||VoxelPlant.read(l,core)!=s||l.hasNeighborSignal(core))return;
            if(paid<WORK_J){feedback(l,pair,add>0?RUNNING:UNPOWERED,paid,stage);continue;}
            var actual=new Batch(l);int answer=bill(actual,pair,true);
            if(answer!=RUNNING){feedback(l,pair,answer,paid,stage);continue;}
            bed.store(paid-WORK_J);
            actual.release();
            if(!bed.isRemoved()){
                WorkshopMeter.observe(bed,l.getGameTime(),PRECISION_BEARING.get(),1,true);
                feedback(l,pair,RUNNING,WORK_J,3);
                PlantMilestone.BEARING.earn(l);
            }
        }
    }
    private FormedBoring(){}
}
