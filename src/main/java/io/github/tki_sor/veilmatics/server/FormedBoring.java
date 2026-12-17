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
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;

/// Production is determined by the occupied voxels, not the volume of their bounding box.
/// Each movable chuck keeps its own funded stroke. The rest of the tool magazine may be rebuilt.
public final class FormedBoring {
    public static final int WORK_J=12000, CYCLE=120, RATE_J=WORK_J*PowerWindow.TICKS/CYCLE, BORE_J=8000;
    public static final int MILL_J=16_000,MILL_TICKS=160,ROUGH_J=8_000;
    private static final int NO_LINING=-12;
    private record Dock(BlockPos pos,Container box,Item only) {}
    private record Pair(BlockPos seat,BlockPos drive,List<BlockPos> inlet,List<BlockPos> outlet,boolean milling) {
        int budget(){return milling?MILL_J:WORK_J;}
        int firstCut(){return milling?ROUGH_J:BORE_J;}
        Item product(){return milling?FORMING_DIE_ITEM.get():PRECISION_BEARING.get();}
    }
    private static final class Line {
        final VoxelPlant.Snapshot shape;
        final List<Pair> pairs;
        final List<BlockPos> shellDocks;
        final List<BlockPos> hatches;
        final Map<BlockPos,Integer> loads;
        int next;
        Line(VoxelPlant.Snapshot s){
            shape=s;
            var stock=new ArrayList<BlockPos>();
            var tools=new ArrayList<BlockPos>();
            var access=new TreeSet<BlockPos>();
            // A passage inside the AABB is not a part. Only faces of an
            // actual machining port can open a stockroom for the whole works.
            var holes=new TreeSet<BlockPos>();
            for(var p:s.parts().values()) if(p.role().equals("stock_port") && p.exposedMask()!=0){access.addAll(ports(p));holes.add(p.pos());}
            hatches=List.copyOf(holes);
            shellDocks=List.copyOf(access);
            for(var q:s.parts().values()){
                if(access.isEmpty() && ports(q).isEmpty()) continue;
                if(q.role().equals("fixture")) stock.add(q.pos());
                if(q.role().equals("spindle") || q.role().equals("profile_spindle")) tools.add(q.pos());
            }
            stock.sort(BlockPos::compareTo); tools.sort(BlockPos::compareTo);
            // Drive zones follow the connected steelwork, not straight-line distance
            // across an empty courtyard. An unplugged cabinet really stops its zone.
            var territory=territory(s);
            var areas=new HashMap<BlockPos,Integer>();
            var plan=new ArrayList<Pair>();
            for(var bed:stock){
                if(tools.isEmpty())break;
                // Deterministic nearest matching; no particular side, layer or template required.
                var nearest=tools.stream().min(Comparator.comparingInt(bed::distManhattan)).orElseThrow();
                tools.remove(nearest);
                var drivenBy=territory.get(bed);areas.merge(drivenBy,1,Integer::sum);
                plan.add(new Pair(bed,drivenBy,ports(s.parts().get(bed)),ports(s.parts().get(nearest)),s.parts().get(nearest).role().equals("profile_spindle")));
            }
            pairs=List.copyOf(plan);loads=Map.copyOf(areas);
        }
        static Map<BlockPos,BlockPos> territory(VoxelPlant.Snapshot s){
            var origins=new TreeSet<BlockPos>(); // equally distant: the central drive first, then coordinate order
            for(var q:s.parts().values())if(q.role().equals("feed_motor")&&q.exposedMask()!=0) origins.add(q.pos());
            var next=new ArrayDeque<BlockPos>();next.add(s.core());next.addAll(origins);
            var visited=new HashMap<BlockPos,BlockPos>();
            for(var start:next)visited.put(start,start);
            while(!next.isEmpty()){
                var cell=next.removeFirst();var source=visited.get(cell);
                for(var d:Direction.values()){
                    var n=cell.relative(d);
                    if(s.parts().containsKey(n)&&visited.putIfAbsent(n,source)==null)next.addLast(n);
                }
            }
            return visited;
        }
        List<Dock> stockrooms(ServerLevel level){
            if(shellDocks.isEmpty())return List.of();
            var live=new ArrayList<Dock>();
            // Resolve the common shell once per stroke, not once per bay. No
            // stock reference survives a tick or keeps a distant chunk loaded.
            for(var p:shellDocks){
                var box=MechanicalPressBlock.inventory(level,p);
                if(box!=null && ComparatorOutput.canMarkChanged(level,p,box))live.add(new Dock(p,box,null));
            }
            // Finish a stroke only onto an actual warehouse, or onto a
            // handoff pocket serving a real outgoing belt. Shortages cannot
            // be masked by speculative stores. The existing trays persist.
            for(var p:hatches){
                var part=ProcessBuffer.get(level,p,false);
                if(part==null || !(part.getBlockState().getBlock() instanceof MachiningPortBlock)
                         || !ComparatorOutput.canNotify(level,p) || SignalLanes.held(level,p))continue;
                boolean outgoing=MachiningPortBlock.hasConveyorOut(level,p,part.getBlockState());
                if(part.hatch==null && !outgoing)continue;
                var h=part.workshop();
                if(!h.machiningTray(FEED).isEmpty())live.add(new Dock(p,h.machiningTray(FEED),IRON_BLANK.get()));
                if(!h.machiningTray(REAGENT).isEmpty())
                    for(var i:new Item[]{COPPER_STRIP.get(),STEEL_PLATE.get(),IRON_PLATE.get(),SHAFT_ITEM.get()})live.add(new Dock(p,h.machiningTray(REAGENT),i));
                if(outgoing){
                    live.add(new Dock(p,h.machiningTray(PRODUCT),PRECISION_BEARING.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),FORMING_DIE_ITEM.get()));
                }
            }
            return live;
        }
        static List<BlockPos> ports(VoxelPlant.Part p){
            var sides=new ArrayList<BlockPos>();
            for(var d:Direction.values()) if(p.exposed(d)) sides.add(p.pos().relative(d));
            return List.copyOf(sides);
        }
    }
    private static final Map<ProcessBuffer,Long> LAST_STROKE=new WeakHashMap<>();
    private static final Map<ProcessBuffer,Line> LINES=new WeakHashMap<>();
    private static Line line(ProcessBuffer core,VoxelPlant.Snapshot s){
        var result=LINES.get(core);
        if(result==null||result.shape!=s){result=new Line(s);LINES.put(core,result);}
        return result;
    }
    static int installed(ServerLevel level,BlockPos core,VoxelPlant.Snapshot s){
        var controller=ProcessBuffer.get(level,core,false);
        return controller==null?0:line(controller,s).pairs.size();
    }
    static int baysOn(ServerLevel level,BlockPos drive,VoxelPlant.Snapshot s){
        if(!s.formed()||s.core()==null)return 0;
        var controller=ProcessBuffer.get(level,s.core(),false);
        return controller==null?0:line(controller,s).loads.getOrDefault(drive,0);
    }
    private static boolean book(Batch batch,BlockPos p,Container box,Item item,int n){
        // A rejected dock cannot leave partial reservations in the live bill.
        var probe=new Batch(batch.level(),new ArrayList<>(batch.changes()));
        if(!probe.sharedReserve(box,p,item,n))return false;
        batch.changes().clear();batch.changes().addAll(probe.changes());return true;
    }
    private static boolean move(Batch bill,List<BlockPos> local,List<Dock> shared,Item item,int n){
        // A dedicated external stock chest still has priority over the shared hatch.
        for(var p:local){
            var box=MechanicalPressBlock.inventory(bill.level(),p);
            if(box!=null && ComparatorOutput.canMarkChanged(bill.level(),p,box) && book(bill,p,box,item,n))return true;
        }
        // An outward belt is a deliberate discharge route. Don't silently
        // mix finished bearings into a neighbouring raw-stock bin merely
        // because that belt is blocked. Dedicated local product bins still win.
        boolean sorted=n>0 && shared.stream().anyMatch(d->d.only==item);
        for(var dock:shared) if((dock.only==item || !sorted && dock.only==null)
                && book(bill,dock.pos,dock.box,item,n))return true;
        return false;
    }
    private static int bill(Batch draft,Pair pair,List<Dock> shared,boolean lining){
        var probe=new Batch(draft.level(),new ArrayList<>(draft.changes()));
        if(pair.milling){
            if(!move(probe,pair.inlet,shared,STEEL_PLATE.get(),-1))return NO_STOCK;
            if(lining && (!move(probe,pair.inlet,shared,IRON_PLATE.get(),-2) || !move(probe,pair.inlet,shared,SHAFT_ITEM.get(),-1)))return NO_LINING;
        }else{
            if(!move(probe,pair.inlet,shared,IRON_BLANK.get(),-1))return NO_STOCK;
            if(lining && !move(probe,pair.inlet,shared,COPPER_STRIP.get(),-1))return NO_LINING;
        }
        if(!move(probe,pair.outlet,shared,pair.product(),1))return JAMMED;
        draft.changes().clear();draft.changes().addAll(probe.changes());
        return RUNNING;
    }
    private static void feedback(ServerLevel l,Pair pair,int mode,int paid,int stage){
        var why=switch(mode){case NO_STOCK->FEED;case NO_LINING->REAGENT;case JAMMED->PRODUCT;case UNPOWERED->POWER;default->null;};
        ProcessBuffer.signal(l,pair.seat,mode==NO_LINING?NO_STOCK:mode,stage+(pair.milling?4:0),false,0,paid*100/pair.budget(),why);
    }
    static void stroke(ServerLevel l,BlockPos core,VoxelPlant.Snapshot s){
        var controller=ProcessBuffer.get(l,core,false);
        if(controller==null||!s.formed()||!"precision".equals(s.family()))return;
        long now=l.getGameTime();
        var last=LAST_STROKE.get(controller);
        if(last!=null && now-last<PowerWindow.TICKS)return;
        LAST_STROKE.put(controller,now);
        var line=line(controller,s);
        int n=line.pairs.size();if(n==0)return;
        boolean stopped=l.hasNeighborSignal(core);int first=line.next;
        line.next=(first+1)%n; // No fixed dock starves under a current-limited generator.
        var shared=line.stockrooms(l);
        // Two bays cannot draw a whole spindle charge against the same single
        // blank. Reserve admission from the live stock before drawing power.
        // Give paid bores priority; within each priority keep round-robin order.
        var admissions=new Batch(l);var ready=new ArrayList<Pair>();
        for(int pass=0;pass<2;pass++)for(int i=0;i<n;i++){
            var pair=line.pairs.get((first+i)%n);var bed=ProcessBuffer.get(l,pair.seat,false);
            if(bed==null || (bed.joules()>0)!=(pass==0))continue;
            int paid=bed.joules(),stage=paid>=pair.firstCut()?2:1;
            if(paid>0 && bed.millingJob!=pair.milling){
                // Leave this specific paid work on its fixture until the original
                // spindle type is refitted; never turn a partly bored bearing into a die.
                ProcessBuffer.signal(l,pair.seat,PAUSED,bed.millingJob?8:4,false,0,
                    paid*100/(bed.millingJob?MILL_J:WORK_J));continue;
            }
            if(stopped){feedback(l,pair,PAUSED,paid,stage);continue;}
            int admitted=bill(admissions,pair,shared,stage==2);
            if(admitted==RUNNING)ready.add(pair);else feedback(l,pair,admitted,paid,stage);
        }
        var delivered=new HashMap<BlockPos,Integer>();
        for(var pair:ready){
            var bed=ProcessBuffer.get(l,pair.seat,false);
            if(bed==null)return;
            int paid=bed.joules(),stage=paid>=pair.firstCut()?2:1;
            int due=Math.min(RATE_J,(stage==2?pair.budget():pair.firstCut())-paid);
            // Never add simulated watts or presell a shared conductor. Each physical
            // drive is an independently metered consumer on whichever line reaches it.
            int nameplate=Math.min(PowerWindow.LINE_J,line.loads.get(pair.drive)*RATE_J);
            int add=due<=0?0:PowerCableBlock.transfer(l,pair.drive,null,due,nameplate,true);
            if(bed.isRemoved())return;
            if(add>0){bed.millingJob=pair.milling;paid+=add;bed.store(paid); if(!pair.drive.equals(core))delivered.merge(pair.drive,add,Integer::sum);}
            // Energy delivery can synchronously change the shape, ports, or pause signal.
            if(controller.isRemoved()||VoxelPlant.read(l,core)!=s||l.hasNeighborSignal(core))return;
            if(paid<pair.budget()){feedback(l,pair,add>0?RUNNING:UNPOWERED,paid,stage);continue;}
            var actual=new Batch(l);int answer=bill(actual,pair,line.stockrooms(l),true);
            if(answer!=RUNNING){feedback(l,pair,answer,paid,stage);continue;}
            bed.store(paid-pair.budget());bed.millingJob=false;
            actual.release();
            if(!bed.isRemoved()){
                WorkshopMeter.observe(bed,l.getGameTime(),pair.product(),1,true);
                feedback(l,pair,RUNNING,pair.budget(),3);
                if(!pair.milling)PlantMilestone.BEARING.earn(l);
            }
        }
        for(var bank:line.loads.entrySet()) if(!bank.getKey().equals(core))
            MachiningDriveBlock.receipt(l,bank.getKey(),delivered.getOrDefault(bank.getKey(),0),bank.getValue());
    }
    private FormedBoring(){}
}
