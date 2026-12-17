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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Phase;

/// Production is determined by the occupied voxels, not the volume of their bounding box.
/// Each movable chuck keeps its own funded stroke. The rest of the tool magazine may be rebuilt.
public final class FormedBoring {
    public static final int WORK_J=12000, CYCLE=120, RATE_J=WORK_J*PowerWindow.TICKS/CYCLE, BORE_J=8000;
    public static final int MILL_J=16_000,MILL_TICKS=160,ROUGH_J=8_000;
    public static final int PUMP_J=20_000,PUMP_TICKS=200;
    public static final int JACKET_J=14_000,JACKET_TICKS=140,JACKET_BORE_J=8_000;
    static final int BEARING=0,DIE=1,PUMP=2,JACKET=3;
    static int cost(int job){return job==JACKET?JACKET_J:job==PUMP?PUMP_J:job==DIE?MILL_J:WORK_J;}
    private static final int NO_LINING=-12;
    private record Dock(BlockPos pos,Container box,Item only) {}
    private record Pair(BlockPos seat,BlockPos drive,List<BlockPos> inlet,List<BlockPos> outlet,int job,ToolTraverse guide) {
        int budget(){return cost(job);}
        int firstCut(){return job==JACKET?JACKET_BORE_J:job==PUMP?PUMP_J/2:job==DIE?ROUGH_J:BORE_J;}
        Item product(){return job==JACKET?FOUNDRY_TUYERE_ITEM.get():job==PUMP?VESSEL_IMPELLER_ITEM.get():job==DIE?FORMING_DIE_ITEM.get():PRECISION_BEARING.get();}
    }
    private static final class Line {
        final VoxelPlant.Snapshot shape;
        final List<Pair> pairs;
        final List<BlockPos> shellDocks;
        final List<BlockPos> hatches;
        final Set<BlockPos> supplyReach;
        final Map<BlockPos,Integer> loads;
        int next;
        Line(ServerLevel level,VoxelPlant.Snapshot s){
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
                if(q.role().equals("fixture") || q.role().equals("rotary_fixture") || q.role().equals("pipe_vise")) stock.add(q.pos());
                if(q.role().equals("spindle") || q.role().equals("profile_spindle")) tools.add(q.pos());
            }
            stock.sort(BlockPos::compareTo); tools.sort(BlockPos::compareTo);
            // Drive zones follow the connected steelwork, not straight-line distance
            // across an empty courtyard. An unplugged cabinet really stops its zone.
            var territory=territory(s);
            var areas=new HashMap<BlockPos,Integer>();
            var plan=new ArrayList<Pair>();
            var sharedGuides=ToolTraverse.build(s,stock,tools);var guides=new HashMap<BlockPos,ToolTraverse>();
            var parked=new HashSet<BlockPos>();var addresses=new TreeMap<BlockPos,BlockPos>();
            if(s.count("traverse")>0)for(var q:s.parts().values())if(q.role().equals("traverse")){
                var old=ProcessBuffer.get(level,q.pos(),false);
                if(old!=null && old.toolCar!=null)addresses.merge(old.toolCar,q.pos(),(a,b)->a.compareTo(b)<=0?a:b);
            }
            for(var guide:sharedGuides){
                var current=addresses.get(guide.tool);
                if(current!=null && !guide.rails.contains(current)){
                    // The carriage is still physically parked beyond a broken
                    // section. Neither side may rematerialize a second cutter.
                    parked.add(current);continue;
                }
                guide.restore(level);if(guide.car>=0)parked.add(guide.rails.get(guide.car));
                for(var seat:guide.docks.keySet())guides.put(seat,guide);
            }
            for(var saved:addresses.entrySet())if(s.parts().containsKey(saved.getKey())
                    &&ToolTraverse.touchesWay(s,saved.getKey())&&tools.contains(saved.getKey()))
                parked.add(saved.getValue());
            if(!addresses.isEmpty())for(var q:s.parts().values())if(q.role().equals("traverse")&&!parked.contains(q.pos())){
                var orphan=ProcessBuffer.get(level,q.pos(),false);
                if(orphan!=null && orphan.toolCar!=null)ToolTraverse.park(level,q.pos(),null,0);
            }
            tools.removeIf(tool->ToolTraverse.touchesWay(s,tool));
            var reg=new HashMap<BlockPos,Set<BlockPos>>();
            for(var bed:stock){
                var traverse=guides.get(bed);
                if(traverse==null && (tools.isEmpty()||ToolTraverse.touchesWay(s,bed)))continue;
                // Deterministic nearest matching; no particular side, layer or template required.
                var nearest=traverse==null?nextTool(s,bed,tools):traverse.tool;
                tools.remove(nearest);
                var drivenBy=territory.get(bed);reg.computeIfAbsent(drivenBy,k->new HashSet<>()).add(nearest);
                boolean profiled=s.parts().get(nearest).role().equals("profile_spindle");
                int process=s.parts().get(bed).role().equals("pipe_vise")?JACKET:profiled?(s.parts().get(bed).role().equals("rotary_fixture")?PUMP:DIE):BEARING;
                plan.add(new Pair(bed,drivenBy,ports(s.parts().get(bed)),ports(s.parts().get(nearest)),process,traverse));
            }
            reg.forEach((zone,spindles)->areas.put(zone,spindles.size()));
            pairs=List.copyOf(plan);loads=Map.copyOf(areas);
            var reach=new HashSet<>(shellDocks);for(var pair:pairs)reach.addAll(pair.inlet);
            supplyReach=Set.copyOf(reach);
        }
        // Find the nearest connected tool through occupied steel, never through
        // a courtyard or maintenance aisle. Only evaluated when the shell changes.
        static BlockPos nextTool(VoxelPlant.Snapshot s,BlockPos bed,List<BlockPos> tools){
            var wanted=new HashSet<>(tools);var seen=new HashSet<BlockPos>();
            var next=new ArrayDeque<BlockPos>(); next.add(bed);seen.add(bed);
            while(!next.isEmpty()){
                BlockPos found=null;int size=next.size();
                for(int i=0;i<size;i++){
                    var pos=next.removeFirst();
                    if(wanted.contains(pos) && (found==null||pos.compareTo(found)<0))found=pos;
                    for(var d:Direction.values()){
                        var peer=pos.relative(d);
                        if(!s.parts().get(pos).exposed(d)&&s.parts().containsKey(peer)&&seen.add(peer))next.addLast(peer);
                    }
                }
                if(found!=null)return found;
            }
            throw new IllegalStateException("Detached tool in one formed snapshot");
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
                    if(!s.parts().get(cell).exposed(d)&&s.parts().containsKey(n)&&visited.putIfAbsent(n,source)==null)next.addLast(n);
                }
            }
            return visited;
        }
        boolean ownsSource(ServerLevel level,Container candidate){
            if(candidate instanceof net.minecraft.world.level.block.entity.BlockEntity block)
                return supplyReach.contains(block.getBlockPos());
            if(candidate instanceof net.minecraft.world.CompoundContainer joined)for(var pos:supplyReach){
                var block=TransportBlockEntity.present(level,pos);
                if(block instanceof Container half && joined.contains(half))return true;
            }
            return false;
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
                    for(var i:new Item[]{COPPER_STRIP.get(),STEEL_PLATE.get(),IRON_PLATE.get(),SHAFT_ITEM.get(),net.minecraft.world.item.Items.COPPER_INGOT,FLUID_PIPE_ITEM.get(),CONTROL_CIRCUIT.get()})live.add(new Dock(p,h.machiningTray(REAGENT),i));
                if(outgoing){
                    live.add(new Dock(p,h.machiningTray(PRODUCT),PRECISION_BEARING.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),FORMING_DIE_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),VESSEL_IMPELLER_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),FOUNDRY_TUYERE_ITEM.get()));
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
        if(result==null||result.shape!=s){result=new Line((ServerLevel)core.getLevel(),s);LINES.put(core,result);}
        return result;
    }
    static int installed(ServerLevel level,BlockPos core,VoxelPlant.Snapshot s){
        var controller=ProcessBuffer.get(level,core,false);
        return controller==null?0:line(controller,s).pairs.size();
    }
    static net.minecraft.network.chat.Component guideStatus(ServerLevel l,BlockPos rail,net.minecraft.network.chat.Component local){
        var s=VoxelPlant.read(l,rail);if(!s.formed()||s.core()==null)return local;
        var c=ProcessBuffer.get(l,s.core(),false);if(c==null)return local;
        for(var pair:line(c,s).pairs){
            var g=pair.guide;
            if(g!=null&&g.owns(rail))
                return local.copy().append("\n").append(net.minecraft.network.chat.Component.translatable("status.veilmatics.traverse_way.district",
                        l.getBlockState(g.tool).getBlock().getName(),g.docks.size()));
        }
        return local;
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
        // A batch requiring two plates can span two separate one-plate bins. Try
        // each debit on a private bill: a missing last piece must leave every bin intact.
        boolean sorted=n>0 && shared.stream().anyMatch(d->d.only==item);
        if(n==1||n==-1){
            for(var p:local){
                var box=MechanicalPressBlock.inventory(bill.level(),p);
                if(box!=null&&ComparatorOutput.canMarkChanged(bill.level(),p,box)&&book(bill,p,box,item,n))return true;
            }
            for(var d:shared)if((d.only==item||!sorted&&d.only==null)&&book(bill,d.pos,d.box,item,n))return true;
            return false;
        }
        var probe=new Batch(bill.level(),new ArrayList<>(bill.changes()));
        var source=new ArrayList<Dock>();
        for(var p:local){
            var box=MechanicalPressBlock.inventory(bill.level(),p);
            if(box!=null && ComparatorOutput.canMarkChanged(bill.level(),p,box))source.add(new Dock(p,box,item));
        }
        for(var dock:shared)if(dock.only==item || !sorted && dock.only==null)source.add(dock);
        int left=Math.abs(n),sign=Integer.signum(n);
        for(var dock:source){
            // In this works the largest multi-piece charge is two. Staging
            // against the same canonical slot prevents duplicate routes or a
            // double chest from promising the same physical input twice.
            while(left>0 && book(probe,dock.pos,dock.box,item,sign))left--;
            if(left==0){bill.changes().clear();bill.changes().addAll(probe.changes());return true;}
        }
        return false;
    }
    private record Cut(Item part,int count,boolean finish){}
    // Loaded lazily after item registration. The machining bill and supply
    // offer read the very same vise charge; neither is a second recipe.
    private static final class Cuts{
        static final List<List<Cut>> BY_JOB=List.of(
            List.of(new Cut(IRON_BLANK.get(),1,false),new Cut(COPPER_STRIP.get(),1,true)),
            List.of(new Cut(STEEL_PLATE.get(),1,false),new Cut(IRON_PLATE.get(),2,true),new Cut(SHAFT_ITEM.get(),1,true)),
            List.of(new Cut(Items.COPPER_INGOT,2,false),new Cut(SHAFT_ITEM.get(),1,false),new Cut(FLUID_PIPE_ITEM.get(),1,true),new Cut(CONTROL_CIRCUIT.get(),1,true)),
            List.of(new Cut(IRON_BLANK.get(),1,false),new Cut(FLUID_PIPE_ITEM.get(),2,false),new Cut(COPPER_STRIP.get(),2,true)));
    }
    private static int bill(Batch draft,Pair pair,List<Dock> shared,boolean lining){
        var probe=new Batch(draft.level(),new ArrayList<>(draft.changes()));
        for(var c:Cuts.BY_JOB.get(pair.job))
            if((lining || !c.finish) && !move(probe,pair.inlet,shared,c.part,-c.count))return c.finish?NO_LINING:NO_STOCK;
        if(!move(probe,pair.outlet,shared,pair.product(),1))return JAMMED;
        draft.changes().clear();draft.changes().addAll(probe.changes());
        return RUNNING;
    }
    /// Quote only the next batch per fitted, signed bay. There is no global
    /// parts teleporter: stock already on a private fixture, in a shared port,
    /// or addressed to another face is provisionally reserved with the usual
    /// slot transaction. A feeder actually sends at most a real beltful.
    static Pull request(ServerLevel l,ProcessBuffer mouth,Direction side,List<ItemStack> traffic,int depth,Container source,int cursor){
        if(traffic.size()>=depth)return Pull.READY;
        var pos=mouth.getBlockPos();if(!MachiningPortBlock.open(mouth.getBlockState(),side)||SignalLanes.held(l,pos))return Pull.stopped(Phase.CLOSED);
        var s=VoxelPlant.read(l,pos);if(!s.formed()||s.core()==null||l.hasNeighborSignal(s.core()))return Pull.IDLE;
        var controller=ProcessBuffer.get(l,s.core(),false);if(controller==null)return Pull.IDLE;
        var line=line(controller,s);if(line.pairs.isEmpty())return Pull.IDLE;
        boolean active=controller.machiningOrder!=null&&!controller.machiningOrder.complete();
        if(!active)for(var drive:line.loads.keySet()){
            var zone=ProcessBuffer.get(l,drive,false);if(zone!=null&&zone.machiningOrder!=null&&!zone.machiningOrder.complete()){active=true;break;}
        }
        if(!active)return Pull.IDLE;
        var shared=line.stockrooms(l);var real=new Batch(l);
        var travelling=new IdentityHashMap<Item,Integer>();for(var p:line.hatches)
            AssemblyTransit.onOrder(l,p).forEach((it,n)->travelling.merge(it,n,Integer::sum));
        var due=new LinkedHashMap<Item,Integer>();var used=new IdentityHashMap<MachiningOrder,Map<Item,Integer>>();
        // Never withdraw a second copy from a barrel already within this machine's reach.
        boolean signed=false;int commissioned=0;
        for(int i=0;i<line.pairs.size()&&commissioned<Math.clamp(depth,1,8);i++){
            var pair=line.pairs.get((i+line.next)%line.pairs.size());
            if(pair.guide!=null&&!pair.guide.serves(pair.seat))continue;
            var local=pair.drive.equals(s.core())?controller:ProcessBuffer.get(l,pair.drive,false);
            var bill=local!=null && local.machiningOrder!=null?local.machiningOrder:controller.machiningOrder;
            if(bill==null||bill.left(pair.product())==0)continue;signed=true;
            var priced=used.computeIfAbsent(bill,k->new IdentityHashMap<>());
            if(priced.getOrDefault(pair.product(),0)>=bill.left(pair.product()))continue;
            // Don't pull more stock for a completely blocked output. This is
            // a proposal on real slots, not a write or speculative product.
            if(!move(real,pair.outlet,shared,pair.product(),1))continue;
            priced.merge(pair.product(),1,Integer::sum);commissioned++;
            for(var cut:Cuts.BY_JOB.get(pair.job)){
                for(int n=0;n<cut.count;n++){
                    if(move(real,pair.inlet,shared,cut.part,-1))continue;
                    var before=travelling.getOrDefault(cut.part,0);
                    if(before>0)travelling.put(cut.part,before-1);
                    else due.merge(cut.part,1,Integer::sum);
                }
            }
        }
        if(due.isEmpty())return signed?Pull.READY:Pull.IDLE;
        var coming=AssemblyTransit.onOrder(l,pos);
        var internal=new IdentityHashMap<Container,Boolean>();
        for(int i=0;i<source.getContainerSize();i++){
            int slot=(cursor+i)%source.getContainerSize();var stack=source.getItem(slot);
            if(stack.isEmpty()||!stack.isComponentsPatchEmpty())continue;
            var part=stack.getItem();var need=due.getOrDefault(part,0);if(need<=0)continue;
            if(internal.computeIfAbsent(StockCarouselEntity.owner(source,slot),c->line.ownsSource(l,c)))continue;
            var tray=part==IRON_BLANK.get()?FEED:REAGENT;
            int stock=mouth.hatch==null?0:mouth.hatch.machiningTray(tray).countItem(part);
            int room=4-stock-coming.getOrDefault(part,0);
            if(room<=0||!WorkshopHatch.accepts(l,mouth,side,part.getDefaultInstance(),false))continue;
            return new Pull(Phase.SENT,slot,part,-1,null,pos,Math.min(room,need));
        }
        return Pull.shortage(due.keySet().iterator().next(),-1);
    }

    private static void feedback(ServerLevel l,Pair pair,int mode,int paid,int stage){
        var why=switch(mode){case NO_STOCK->FEED;case NO_LINING->REAGENT;case JAMMED->PRODUCT;case UNPOWERED->POWER;default->null;};
        ProcessBuffer.signal(l,pair.seat,mode==NO_LINING?NO_STOCK:mode,stage+pair.job*4,false,0,paid*100/pair.budget(),why);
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
        var allocated=new HashSet<ToolTraverse>();
        // Limit admission globally by this physical control's signed quantity,
        // not per fixture. If one article remains, only one cutter can charge.
        var tickets=new IdentityHashMap<Pair,ProcessBuffer>();
        var quotas=new IdentityHashMap<MachiningOrder,Map<Item,Integer>>();
        for(int pass=0;pass<4;pass++)for(int i=0;i<n;i++){
            var pair=line.pairs.get((first+i)%n);var bed=ProcessBuffer.get(l,pair.seat,false);
            if(bed==null)continue;
            var guide=pair.guide;
            if(guide!=null&&!guide.serves(pair.seat)){
                if(pass==0)feedback(l,pair,PAUSED,bed.joules(),bed.joules()>=pair.firstCut()?2:1);
                if(pair.seat.equals(guide.target))guide.target=null;continue;
            }
            int priority=bed.joules()>0?0:guide==null?2:pair.seat.equals(guide.target)?1:pair.seat.equals(guide.lastFinished)?3:2;
            if(priority!=pass || (guide!=null&&allocated.contains(guide)))continue;
            int paid=bed.joules(),stage=paid>=pair.firstCut()?2:1;
            if(paid>0 && bed.machiningJob!=pair.job){
                // Leave this specific paid work on its fixture until the original
                // spindle type is refitted; never turn a partly bored bearing into a die.
                ProcessBuffer.signal(l,pair.seat,PAUSED,(bed.machiningJob+1)*4,false,0,
                    paid*100/cost(bed.machiningJob));continue;
            }
            if(stopped){feedback(l,pair,PAUSED,paid,stage);continue;}
            var zone=pair.drive.equals(core)?controller:ProcessBuffer.get(l,pair.drive,false);
            var reader=zone!=null&&zone.machiningOrder!=null?zone:controller;
            var paper=reader.machiningOrder;
            if(paper!=null && paper.left(pair.product())<=quotas.getOrDefault(paper,Map.of()).getOrDefault(pair.product(),0)){
                feedback(l,pair,PAUSED,paid,stage);
                if(guide!=null&&pair.seat.equals(guide.target))guide.target=null;
                continue;
            }
            int admitted=bill(admissions,pair,shared,stage==2);
            if(admitted==RUNNING){
                ready.add(pair);
                if(paper!=null){tickets.put(pair,reader);quotas.computeIfAbsent(paper,k->new IdentityHashMap<>()).merge(pair.product(),1,Integer::sum);}
                if(guide!=null){allocated.add(guide);guide.target=pair.seat;}
            }else{
                feedback(l,pair,admitted,paid,stage);
                if(guide!=null && pair.seat.equals(guide.target))guide.target=null;
            }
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
            if(pair.guide!=null && !pair.guide.docked(pair.seat)){
                int moved=pair.guide.advance(l,pair.drive,pair.seat,nameplate,s);
                if(!pair.drive.equals(core) && moved>0)delivered.merge(pair.drive,moved,Integer::sum);
                if(controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                feedback(l,pair,moved>0?IDLE:pair.guide.trackOccupied()?PAUSED:UNPOWERED,paid,stage);continue;
            }
            int add=due<=0?0:PowerCableBlock.transfer(l,pair.drive,null,due,nameplate,true);
            if(bed.isRemoved())return;
            if(add>0){bed.machiningJob=pair.job;paid+=add;bed.store(paid); if(!pair.drive.equals(core))delivered.merge(pair.drive,add,Integer::sum);}
            // Energy delivery can synchronously change the shape, ports, or pause signal.
            if(controller.isRemoved()||VoxelPlant.read(l,core)!=s||l.hasNeighborSignal(core))return;
            if(paid<pair.budget()){feedback(l,pair,add>0?RUNNING:UNPOWERED,paid,stage);continue;}
            var actual=new Batch(l);int answer=bill(actual,pair,line.stockrooms(l),true);
            if(answer!=RUNNING){feedback(l,pair,answer,paid,stage);continue;}
            var reader=tickets.get(pair);
            if(reader!=null&&(reader.isRemoved()||reader.machiningOrder==null||reader.machiningOrder.left(pair.product())==0))continue;
            bed.store(paid-pair.budget());bed.machiningJob=BEARING;
            // Capture the receipt immediately before the witnessed stock transfer.
            // Notify comparators afterwards: callbacks see both stock and counts.
            if(reader!=null){reader.machiningOrder.note(pair.product());reader.setChanged();}
            if(pair.guide!=null){pair.guide.lastFinished=pair.seat;pair.guide.target=null;}
            actual.release();
            if(reader!=null)MachiningOrder.changed(reader);
            if(!bed.isRemoved()){
                WorkshopMeter.observe(bed,l.getGameTime(),pair.product(),1,true);
                feedback(l,pair,RUNNING,pair.budget(),3);
                if(pair.job==BEARING)PlantMilestone.BEARING.earn(l);
            }
        }
        for(var bank:line.loads.entrySet()) if(!bank.getKey().equals(core))
            MachiningDriveBlock.receipt(l,bank.getKey(),delivered.getOrDefault(bank.getKey(),0),bank.getValue());
    }
    private FormedBoring(){}
}
