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
    static final int BEARING=0,DIE=1,PUMP=2,JACKET=3,BEAM=4,PALLET_BORE=5,PALLET_LINE=6,TUBE_PLATE=7,FILTER_PLATE=8,CRANK=9,EMITTER=10,FORGED_CRANK=11,WHEEL_RIM=12;
    public static Item ringStock(){return TurnWork.forgedRing();}
    public static int rimWorkJ(){return TurnWork.RIM_WORK;}
    public static Item steppedBlank(){return TurnWork.stepped();}
    public static int forgedCrankWorkJ(){return TurnWork.work(FORGED_CRANK);}
    public static Item emitterProduct(){return TurnWork.emitter();}
    public static int indexWorkJ(boolean four){return TurnWork.work(four?EMITTER:CRANK);}
    public static int indexTravelJ(int x,int z){return TurnWork.DETENTS*TurnWork.tariff(x,z);}
    public static int indexExampleTicks(boolean four){return CYCLE*indexWorkJ(four)/WORK_J+TurnWork.DETENTS*PowerWindow.TICKS;}
    public static int templateWorkJ(boolean intake){return DrillGrid.cost(intake?FILTER_PLATE:TUBE_PLATE);}
    static int cost(int job){return CenterLathe.job(job)?CenterLathe.cut(job):TurnWork.job(job)?TurnWork.work(job):DrillGrid.isJob(job)?DrillGrid.cost(job):job==PALLET_BORE?BORE_J:job==PALLET_LINE?WORK_J-BORE_J:job==JACKET?JACKET_J:job==PUMP?PUMP_J:job==DIE?MILL_J:WORK_J;}
    private static final int NO_LINING=-12;
    private record Dock(BlockPos pos,Container box,Item only) {}
    private record Pair(BlockPos seat,BlockPos drive,List<BlockPos> inlet,List<BlockPos> outlet,int job,int alternative,CutterMotion guide,BeamRun clamp,int quantity,PalletChanger.Fit palletBin,DrillGrid grid,DrillGrid.Path program,TurnWork.Ring table,CenterLathe.Run between) {
        Pair use(int next){return next==job?this:new Pair(seat,drive,inlet,outlet,next,job,guide,clamp,quantity,palletBin,grid,program,table,between);}
        Pair select(ServerLevel l,ProcessBuffer bed,MachiningOrder bill,Map<Item,Integer> reserved,List<Dock> stores){
            if(between!=null){
                if(bed!=null&&bed.latheTail!=null&&CenterLathe.job(bed.machiningJob))return use(bed.machiningJob);
                if(bill==null&&!between.feed().isEmpty()){int natural=BarFeedCradle.natural(l,between);if(natural>=0)return use(natural);}
                if(bill!=null)for(var row:bill.bill.rows()){int next=CenterLathe.job(row.item());if(between.fits(next)&&bill.left(row.item())>reserved.getOrDefault(row.item(),0))return use(next);}
                return this;
            }
            if(table!=null&&bill!=null&&bed!=null&&bed.turn!=null&&bed.turn.fits(table)){
                boolean committed=bed.joules()>0||bed.turn.engaged();
                if(committed&&TurnWork.job(bed.machiningJob)&&table.fits(bed.machiningJob))return use(bed.machiningJob);
                if(!committed)for(var row:bill.bill.rows()){
                    int j=row.item()==ENGINE_CRANK_THROW_ITEM.get()?CRANK:row.item()==BULL_WHEEL_ITEM.get()?WHEEL_RIM:row.item()==TurnWork.emitter()?EMITTER:-1;
                    // Pay for the actual forged blank on the bed or in this machine's
                    // reachable stockrooms. An empty supplier elsewhere cannot select it.
                    if(j==CRANK&&TurnWork.stepped()!=Items.AIR&&move(new Batch(l),inlet,stores,TurnWork.stepped(),-1))j=FORGED_CRANK;
                    if(j>=0&&table.fits(j)&&bill.left(row.item())>reserved.getOrDefault(row.item(),0))return use(j);
                }
            }
            if(grid!=null&&bill!=null){
                if(bed!=null&&bed.joules()>0&&DrillGrid.isJob(bed.machiningJob)){
                    // Adding a jig to a paid panel is harmless. Losing the actual
                    // guides already referenced by that panel must not move its holes.
                    if(grid.retains(bed.drillPath))return programmed(bed.drillPath);
                    return this;
                }
                if(bed!=null&&bed.joules()==0&&bed.beamCount==0)for(var row:bill.bill.rows()){
                    var p=row.item()==BORE_EXCHANGER_ITEM.get()?grid.tubes():row.item()==SHORE_INTAKE_ITEM.get()?grid.screen():null;
                    if(p!=null&&bill.left(row.item())>reserved.getOrDefault(row.item(),0))return programmed(p);
                }
            }
            // A paid blank retains its tooling datum and length through a rebuild.
            if(clamp!=null&&bill!=null){
                int remaining=bill.left(PORTAL_SPAR_ITEM.get())-reserved.getOrDefault(PORTAL_SPAR_ITEM.get(),0);
                boolean begun=bed!=null&&(bed.joules()>0||bed.beamCount>0);
                if(begun&&bed.machiningJob==BEAM&&clamp.stop().equals(bed.beamEnd)&&bed.beamCount>0&&remaining>=bed.beamCount)
                    return asBeam(bed.beamCount);
                if(!begun&&remaining>0)return asBeam(Math.min(clamp.capacity(),remaining));
            }
            if(alternative==job||!(guide instanceof PortalTraverse portal)||(!portal.turret&&!portal.exchange))return this;
            // Never transform a job that already has paid cuts on this fixture.
            if(bed!=null&&bed.joules()>0)return use(bed.machiningJob==alternative?alternative:job);
            var holder=ProcessBuffer.get(l,portal.p,false);if(holder==null)return this;
            var alt=use(alternative);if(bill==null)return l.hasNeighborSignal(portal.tool)?alt:this;
            var first=portal.exchange?holder.toolType==2?alt:this:holder.turretSteps>=TurretIndex.STEPS/2?alt:this;
            var other=first==this?alt:this;
            boolean firstWanted=bill.left(first.product())>reserved.getOrDefault(first.product(),0);
            if(portal.exchange&&firstWanted&&bill.left(other.product())>reserved.getOrDefault(other.product(),0)
                    &&!ToolExchange.available(l,portal,ToolExchange.need(first.job))&&ToolExchange.available(l,portal,ToolExchange.need(other.job)))return other;
            return firstWanted?first:other;
        }
        Pair programmed(DrillGrid.Path path){return new Pair(seat,drive,inlet,outlet,path.job(),alternative,guide,clamp,1,null,grid,path,table,between);}
        Pair asBeam(int n){return new Pair(seat,drive,inlet,clamp.exit(),BEAM,alternative,guide,clamp,n,palletBin,grid,null,table,between);}
        int budget(){return job==BEAM?BeamRun.budget(quantity):cost(job);}
        int boundary(int paid,int stage){return TurnWork.job(job)?TurnWork.next(job,paid):program!=null?program.next(paid):job==BEAM?clamp.nextBoundary(paid,quantity):stage==2?budget():firstCut();}
        BlockPos contact(int paid){return program!=null?program.target(seat,paid):job==BEAM?clamp.contact(paid,quantity):seat;}
        int firstCut(){return job==WHEEL_RIM?budget():TurnWork.job(job)?budget()/2:program!=null?DrillGrid.bored(job):(job==PALLET_BORE||job==PALLET_LINE)?budget():job==BEAM?BeamRun.SETUP_J:job==JACKET?JACKET_BORE_J:job==PUMP?PUMP_J/2:job==DIE?ROUGH_J:BORE_J;}
        Item product(){return CenterLathe.job(job)?CenterLathe.product(job):job==CRANK||job==FORGED_CRANK?ENGINE_CRANK_THROW_ITEM.get():job==WHEEL_RIM?BULL_WHEEL_ITEM.get():job==EMITTER?TurnWork.emitter():job==TUBE_PLATE?BORE_EXCHANGER_ITEM.get():job==FILTER_PLATE?SHORE_INTAKE_ITEM.get():job==PALLET_BORE?LOADED_BEARING_PALLET.get():job==BEAM?PORTAL_SPAR_ITEM.get():job==JACKET?FOUNDRY_TUYERE_ITEM.get():job==PUMP?VESSEL_IMPELLER_ITEM.get():job==DIE?FORMING_DIE_ITEM.get():PRECISION_BEARING.get();}
    }
    private static final class Line {
        final VoxelPlant.Snapshot shape;
        final List<Pair> pairs;
        final Map<BlockPos,PalletChanger.Fit> rimPorts=new HashMap<>();
        final Map<PortalTraverse,BlockPos> portalDrives;
        final Map<BlockPos,PortalTraverse.Interference> portalConflicts=new HashMap<>();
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
                if(q.role().equals("fixture") || q.role().equals("rotary_fixture") || q.role().equals("pipe_vise")||q.role().equals("turning_head")) stock.add(q.pos());
                if(q.role().equals("spindle") || q.role().equals("profile_spindle")) tools.add(q.pos());
            }
            stock.sort(BlockPos::compareTo); tools.sort(BlockPos::compareTo);
            // Drive zones follow the connected steelwork, not straight-line distance
            // across an empty courtyard. An unplugged cabinet really stops its zone.
            var territory=territory(s);
            var areas=new HashMap<BlockPos,Integer>();
            var plan=new ArrayList<Pair>();
            var guides=new HashMap<BlockPos,CutterMotion>();
            var underBridge=new HashSet<BlockPos>();
            var perPortal=new LinkedHashMap<PortalTraverse,BlockPos>();
            if(s.count("portal_datum")>0)for(var portal:PortalTraverse.build(level,s,stock,tools,portalConflicts)){
                portal.restore(level);perPortal.put(portal,territory.get(portal.p));for(var seat:portal.seats){guides.put(seat,portal);underBridge.add(seat);}
            }
            portalDrives=Map.copyOf(perPortal);
            var sharedGuides=ToolTraverse.build(s,stock.stream().filter(b->!underBridge.contains(b)).toList(),tools);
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
                boolean head=s.parts().get(bed).role().equals("turning_head");
                var between=head?CenterLathe.fit(s,bed):null;if(head&&between==null)continue;
                var traverse=head?null:guides.get(bed);
                if(traverse==null && (tools.isEmpty()||!head&&ToolTraverse.touchesWay(s,bed)))continue;
                // Deterministic nearest matching; no particular side, layer or template required.
                var nearest=traverse==null?nextTool(s,bed,tools):traverse.tool;
                tools.remove(nearest);
                var drivenBy=territory.get(bed);reg.computeIfAbsent(drivenBy,k->new HashSet<>()).add(nearest);
                boolean profiled=s.parts().get(nearest).role().equals("profile_spindle");
                int process=s.parts().get(bed).role().equals("pipe_vise")?JACKET:profiled?(s.parts().get(bed).role().equals("rotary_fixture")?PUMP:DIE):BEARING;
                if(head)process=CenterLathe.LIGHT;int alternate=process;
                if(traverse instanceof PortalTraverse g&&(g.turret||g.exchange)&&!s.parts().get(bed).role().equals("pipe_vise")){
                    process=BEARING;alternate=s.parts().get(bed).role().equals("rotary_fixture")?PUMP:DIE;
                }
                var clamp=traverse instanceof PortalTraverse g&&(g.turret||g.exchange||profiled)?g.lengths.get(bed):null;
                // A changer physically registered to this fixture breaks the bearing cycle
                // at its real 8 kJ bore. With no changer the original complete cut is unchanged.
                var changer=s.parts().get(bed).role().equals("fixture")?PalletChanger.bin(s,bed):null;
                if(changer!=null){
                    process=profiled?PALLET_LINE:PALLET_BORE;alternate=process;clamp=null;
                    if(traverse instanceof PortalTraverse g&&(g.turret||g.exchange)){process=PALLET_BORE;alternate=PALLET_LINE;}
                }
                var grid=changer==null&&traverse instanceof PortalTraverse g&&(!profiled||g.turret||g.exchange)?g.drillGrids.get(bed):null;
                var table=s.parts().get(bed).role().equals("rotary_fixture")&&(profiled||alternate!=process)?TurnWork.Ring.fit(s,bed):null;
                if(table!=null){var landing=PalletChanger.bin(s,bed);if(landing!=null)rimPorts.put(bed,landing);}
                var deck=ProcessBuffer.get(level,bed,false);
                if(deck!=null&&(table!=null||deck.turn!=null)){deck.turningTable().shape(deck,table);if(table!=null)deck.turn.pointAt(deck,nearest);}
                plan.add(new Pair(bed,drivenBy,ports(s.parts().get(bed)),ports(s.parts().get(nearest)),process,alternate,traverse,clamp,1,changer,grid,null,table,between));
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
                    for(var i:new Item[]{COPPER_STRIP.get(),STEEL_PLATE.get(),IRON_PLATE.get(),SHAFT_ITEM.get(),net.minecraft.world.item.Items.COPPER_INGOT,FLUID_PIPE_ITEM.get(),CONTROL_CIRCUIT.get(),Items.IRON_BARS,PRECISION_BEARING.get(),MOTOR_COIL.get(),MOON_LENS_ITEM.get(),MOON_STEEL.get(),PLANT_FRAME_ITEM.get(),TurnWork.stepped(),TurnWork.forgedRing()})live.add(new Dock(p,h.machiningTray(REAGENT),i));
                if(outgoing){
                    live.add(new Dock(p,h.machiningTray(PRODUCT),PRECISION_BEARING.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),FORMING_DIE_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),VESSEL_IMPELLER_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),FOUNDRY_TUYERE_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),LOADED_BEARING_PALLET.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),BORE_EXCHANGER_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),SHORE_INTAKE_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),ENGINE_CRANK_THROW_ITEM.get()));
                    live.add(new Dock(p,h.machiningTray(PRODUCT),BULL_WHEEL_ITEM.get()));
                    if(TurnWork.emitter()!=Items.AIR)live.add(new Dock(p,h.machiningTray(PRODUCT),TurnWork.emitter()));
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
            if(g instanceof ToolTraverse track&&track.owns(rail))
                return local.copy().append("\n").append(net.minecraft.network.chat.Component.translatable("status.veilmatics.traverse_way.district",
                        l.getBlockState(g.tool).getBlock().getName(),track.docks.size()));
        }
        return local;
    }
    static net.minecraft.network.chat.Component setupPortal(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
        var core=s.core()==null?null:ProcessBuffer.get(l,s.core(),false);
        var clash=core==null?null:line(core,s).portalConflicts.get(p);
        return clash==null?net.minecraft.network.chat.Component.translatable("status.veilmatics.portal_headstock.setup"):clash.describe();
    }
    static net.minecraft.network.chat.Component portalReadout(ServerLevel l,BlockPos datum,Item item,VoxelPlant.Snapshot s){
        var c=s.core()==null?null:ProcessBuffer.get(l,s.core(),false);
        if(c!=null&&s.formed())for(var g:line(c,s).portalDrives.keySet())if(g.p.equals(datum))return g.readout(l,item);
        return net.minecraft.network.chat.Component.translatable("status.veilmatics.portal_headstock.stranded",item.getDefaultInstance().getHoverName());
    }
    static net.minecraft.network.chat.Component depthInfo(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s,net.minecraft.network.chat.Component msg){
        if(s.core()==null||!s.formed())return msg;
        var h=ProcessBuffer.get(l,p,false);var c=ProcessBuffer.get(l,s.core(),false);if(h==null||c==null)return msg;
        for(var g:line(c,s).portalDrives.keySet())if(p.equals(g.p)){
            if(h.quillDepth>g.sleeves)return msg.copy().append("\n").append(net.minecraft.network.chat.Component.translatable("status.veilmatics.quill_stage.refit",h.quillDepth-g.sleeves));
            var q=g.blockedColumn;if(q!=null)return msg.copy().append("\n").append(net.minecraft.network.chat.Component.translatable("status.veilmatics.quill_stage.blocked",q.getX(),q.getY(),q.getZ()));
            if(g.sleeves>0)return msg.copy().append("\n").append(net.minecraft.network.chat.Component.translatable("status.veilmatics.quill_stage.travel",h.quillDepth,g.sleeves));
        }
        return msg;
    }
    static TurnWork.Ring fittedRing(ServerLevel l,BlockPos at,VoxelPlant.Snapshot s){
        var body=s.core()==null?null:ProcessBuffer.get(l,s.core(),false);
        if(body!=null&&s.formed())for(var p:line(body,s).pairs)if(p.table!=null&&p.seat.getY()==at.getY()){
            var offset=new Faceplate.Jaw(at.getX()-p.seat.getX(),at.getZ()-p.seat.getZ());
            if(at.equals(p.seat)||p.table.plan().engaged().contains(offset))return p.table;
        }
        return null;
    }
    static DrillGrid templateAt(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
        var c=s.core()==null?null:ProcessBuffer.get(l,s.core(),false);
        if(c!=null&&s.formed())for(var g:line(c,s).portalDrives.keySet())for(var grid:g.drillGrids.values())
            if(grid.holes().contains(p))return grid;
        return null;
    }
    static BeamRun spanFor(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
        var c=ProcessBuffer.get(l,s.core(),false);if(c!=null)for(var pair:line(c,s).pairs)
            if(pair.clamp!=null&&pair.clamp.stop().equals(p))return pair.clamp;
        return null;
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
            // Reserve each actual input against the same batch. Staging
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
            List.of(new Cut(IRON_BLANK.get(),1,false),new Cut(FLUID_PIPE_ITEM.get(),2,false),new Cut(COPPER_STRIP.get(),2,true)),
            List.of(new Cut(STEEL_PLATE.get(),2,false),new Cut(SHAFT_ITEM.get(),1,true)),
            List.of(new Cut(IRON_BLANK.get(),1,false)),List.of(new Cut(COPPER_STRIP.get(),1,false)),
            List.of(new Cut(STEEL_PLATE.get(),1,false),new Cut(FLUID_PIPE_ITEM.get(),2,true),new Cut(COPPER_STRIP.get(),3,true)),
            List.of(new Cut(IRON_PLATE.get(),1,false),new Cut(Items.IRON_BARS,3,true),new Cut(FLUID_PIPE_ITEM.get(),2,true),new Cut(COPPER_STRIP.get(),1,true)),
            List.of(new Cut(STEEL_PLATE.get(),2,false),new Cut(SHAFT_ITEM.get(),2,true),new Cut(PRECISION_BEARING.get(),1,true)),
            List.of(new Cut(MOON_STEEL.get(),2,false),new Cut(PLANT_FRAME_ITEM.get(),1,false),new Cut(MOTOR_COIL.get(),1,true),new Cut(MOON_LENS_ITEM.get(),1,true)),
            List.of(new Cut(TurnWork.stepped(),1,false),new Cut(STEEL_PLATE.get(),1,false),new Cut(PRECISION_BEARING.get(),1,true)),
            List.of(new Cut(TurnWork.forgedRing(),1,false),new Cut(PRECISION_BEARING.get(),1,true)),
            List.of(new Cut(SHAFT_ITEM.get(),2,false),new Cut(PRECISION_BEARING.get(),1,true)),
            List.of(new Cut(SHAFT_ITEM.get(),3,false),new Cut(STEEL_PLATE.get(),2,true)),
            List.of(new Cut(ROLLED_STEEL_SLEEVE.get(),1,false),new Cut(net.minecraft.world.item.Items.PISTON,1,true),new Cut(COPPER_STRIP.get(),2,true),new Cut(STEAM_DUCT_ITEM.get(),1,true)),
            List.of(new Cut(BENDING_ROLL_ITEM.get(),1,false)),List.of(new Cut(BENDING_ROLL_ITEM.get(),1,false)));
    }
    // Use exactly the same destination when quoting a signed job and when
    // committing its cut. A travelling cutter holds its own piece first.
    private static boolean hasExit(Batch probe,Pair pair,List<Dock> shared){
        if(pair.job==BEAM)return move(probe,pair.outlet,List.of(),pair.product(),pair.quantity);
        if(pair.guide instanceof PortalTraverse g){
            var housing=ProcessBuffer.get(probe.level(),g.p,false);
            return housing!=null && housing.trayOnPortal().isEmpty() && book(probe,g.p,housing.trayOnPortal(),pair.product(),1);
        }
        if(pair.palletBin!=null)for(var p:pair.outlet){
            if(!probe.level().isLoaded(p)||!probe.level().getBlockState(p).is(net.minecraft.world.level.block.Blocks.HOPPER))continue;
            var hopper=PalletChanger.magazine(probe.level(),p);
            if(hopper!=null && book(probe,p,hopper,pair.product(),1))return true;
        }
        return move(probe,pair.outlet,shared,pair.product(),1);
    }
    private static boolean blank(Batch b,Pair pair,List<Dock> stores,Item item,int n){
        return pair.between!=null&&!pair.between.feed().isEmpty()?BarFeedCradle.reserve(b,pair.between,item,n):move(b,pair.inlet,stores,item,-n);
    }
    private static boolean holdsStock(Pair pair,ProcessBuffer bed){
        return pair.job==BEAM && bed!=null && bed.beamCount==pair.quantity && pair.clamp.stop().equals(bed.beamEnd);
    }
    private static boolean takeSteel(Batch stock,Pair pair,List<Dock> shared){
        for(var c:Cuts.BY_JOB.get(BEAM))if(!move(stock,pair.inlet,shared,c.part,-c.count*pair.quantity))return false;
        return true;
    }
    private static int bill(Batch draft,Pair pair,List<Dock> shared,boolean lining){
        var probe=new Batch(draft.level(),new ArrayList<>(draft.changes()));
        if(pair.palletBin!=null){
            // At the finishing operation the *same* physical carrier becomes empty.
            // Quote its pocket together with the material and product; a jam cannot
            // consume a liner or issue a spare pallet. Only the outside magazine counts.
            var at=pair.palletBin.bin(); var box=PalletChanger.magazine(draft.level(),at);
            if(box==null || !book(probe,at,box,pair.job==PALLET_LINE?LOADED_BEARING_PALLET.get():MACHINING_PALLET.get(),-1))
                return NO_STOCK;
            if(pair.job==PALLET_LINE){
                var drop=pair.palletBin.returnPos(draft.level());var returns=PalletChanger.magazine(draft.level(),drop);
                if(!book(probe,returns==null?at:drop,returns==null?box:returns,MACHINING_PALLET.get(),1))return JAMMED;
            }
        }
        if(pair.between!=null&&(!pair.between.fits(pair.job)||!pair.between.clear(draft.level(),pair.job)))return NO_STOCK;
        if(pair.job==BEAM){
            var bed=ProcessBuffer.get(draft.level(),pair.seat,false);
            if(!holdsStock(pair,bed) && !takeSteel(probe,pair,shared))return NO_STOCK;
        }else for(var c:Cuts.BY_JOB.get(pair.job))
            if(!(pair.job==WHEEL_RIM&&!c.finish&&RimHandling.clamped(draft.level(),pair.seat))&&(lining || !c.finish) && !(CenterLathe.job(pair.job)&&!c.finish&&ProcessBuffer.get(draft.level(),pair.seat,false).latheTail!=null)&& !(pair.between!=null&&!c.finish?blank(probe,pair,shared,c.part,c.count*pair.quantity):move(probe,pair.inlet,shared,c.part,-c.count*pair.quantity)))return c.finish?NO_LINING:NO_STOCK;
        if(!hasExit(probe,pair,shared))return JAMMED;
        draft.changes().clear();draft.changes().addAll(probe.changes());
        return RUNNING;
    }
    /// Quote only the next batch per fitted, signed bay. There is no global
    /// parts teleporter: stock already on a private fixture, in a shared port,
    /// or addressed to another face is provisionally reserved with the usual
    /// slot transaction. A feeder actually sends at most a real beltful.
    static Pull barCall(ServerLevel l,BarFeedTray inlet,List<TransportBlockEntity> carriers,int depth,Container source,int cursor){
        if(carriers.size()>=depth)return Pull.READY;
        var route=BarRackCall.follow(l,inlet);if(route==null)return Pull.stopped(Phase.CLOSED);
        var core=route.shape().core();if(core==null)return Pull.IDLE;
        var main=ProcessBuffer.get(l,core,false);if(main==null)return Pull.IDLE;
        var plant=line(main,route.shape());var stores=plant.stockrooms(l);var priced=new IdentityHashMap<MachiningOrder,Map<Item,Integer>>();
        for(int i=0;i<plant.pairs.size();i++){
            var unit=plant.pairs.get((i+plant.next)%plant.pairs.size());var bed=ProcessBuffer.get(l,unit.seat,false);
            if(bed==null)continue;
            var local=unit.drive.equals(core)?main:ProcessBuffer.get(l,unit.drive,false);
            var bill=local!=null&&local.machiningOrder!=null?local.machiningOrder:main.machiningOrder;
            if(bill==null||bill.complete())continue;
            var used=priced.computeIfAbsent(bill,k->new IdentityHashMap<>());unit=unit.select(l,bed,bill,used,stores);
            if(bill.left(unit.product())<=used.getOrDefault(unit.product(),0))continue;
            boolean mine=unit.seat.equals(route.seat());
            if(mine&&(unit.between==null||!unit.between.fits(unit.job)||!unit.between.clear(l,unit.job)||bed.latheTail!=null))return Pull.READY;
            if(!hasExit(new Batch(l),unit,stores))continue;
            used.merge(unit.product(),unit.quantity,Integer::sum);if(!mine)continue;
            var wanted=CenterLathe.blank(unit.job);int n=CenterLathe.pieces(unit.job);
            if(unit.between.feed().size()<n)return Pull.stopped(Phase.CLOSED);
            int held=0;
            for(var slot:route.pockets()){
                if(slot==source)return Pull.READY;
                var rod=slot.getItem(0);if(!rod.isEmpty()&&(!rod.is(wanted)||!rod.isComponentsPatchEmpty()))return Pull.stopped(Phase.STRAY);
                held+=rod.getCount();
            }
            for(var carrier:carriers)if(!carrier.sealedCargo()&&carrier.plainCargo()==wanted)held++;
            held+=AssemblyTransit.onOrder(l,inlet.getBlockPos()).getOrDefault(wanted,0);
            if(held>=n)return Pull.READY;
            for(int j=0;j<source.getContainerSize();j++){int slot=(cursor+j)%source.getContainerSize();var rod=source.getItem(slot);
                if(!rod.is(wanted)||!rod.isComponentsPatchEmpty())continue;
                return new Pull(Phase.SENT,slot,wanted,-1,null,inlet.getBlockPos(),n-held);}
            return Pull.shortage(wanted,-1);
        }return Pull.IDLE;
    }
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
            if(bill==null)continue;
            var priced=used.computeIfAbsent(bill,k->new IdentityHashMap<>());
            pair=pair.select(l,ProcessBuffer.get(l,pair.seat,false),bill,priced,shared);
            if(bill.left(pair.product())==0)continue;signed=true;
            if(priced.getOrDefault(pair.product(),0)>=bill.left(pair.product()))continue;
            // Don't pull more stock for a completely blocked output. This is
            // a proposal on real slots, not a write or speculative product.
            if(!hasExit(real,pair,shared))continue;
            priced.merge(pair.product(),pair.quantity,Integer::sum);commissioned++;
            if(holdsStock(pair,ProcessBuffer.get(l,pair.seat,false)))continue;
            var held=ProcessBuffer.get(l,pair.seat,false);if(pair.between!=null&&(!pair.between.fits(pair.job)||!pair.between.clear(l,pair.job)||held!=null&&held.latheTail!=null&&(!held.latheTail.equals(pair.between.end())||CenterLathe.profileJob(pair.job)&&held.latheMarks!=pair.between.marks())))continue;
            for(var cut:Cuts.BY_JOB.get(pair.job)){
                if(pair.between!=null&&!cut.finish&&held!=null&&held.latheTail!=null)continue;
                if(pair.job==WHEEL_RIM&&!cut.finish&&RimHandling.clamped(l,pair.seat))continue;
                // Side-hatch dispatch supplies collars and fittings, not the feed bar.
                // A short external rack cannot be padded with imaginary bars from another dock.
                if(pair.between!=null&&!cut.finish&&!pair.between.feed().isEmpty())continue;
                for(int n=0;n<cut.count*pair.quantity;n++){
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
        if(pair.job==WHEEL_RIM){var ring=ProcessBuffer.get(l,pair.seat,false);if(ring!=null)RimExchange.report(l,ring);}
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
        boolean stopped=l.hasNeighborSignal(core);
        var delivering=new HashSet<CutterMotion>();var freightJ=new HashMap<BlockPos,Integer>();
        for(var e:line.portalDrives.entrySet()){
            var g=e.getKey();
            if(!g.carrying(l)){
                var h=ProcessBuffer.get(l,g.p,false);
                if(g.exchange&&h!=null&&h.toolType>0&&(h.toolReturning||g.seats.isEmpty())){
                    delivering.add(g);
                    int used=stopped?0:ToolExchange.change(l,g,e.getValue(),0,RATE_J,s);
                    if(used>0&&!e.getValue().equals(core))freightJ.merge(e.getValue(),used,Integer::sum);
                    if(controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                }
                continue;
            }
            delivering.add(g);
            if(!stopped){int paid=g.deliver(l,e.getValue(),RATE_J,s);if(paid>0&&!e.getValue().equals(core))freightJ.merge(e.getValue(),paid,Integer::sum);}
            if(controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
        }
        int n=line.pairs.size();if(n==0)return;
        int first=line.next;
        line.next=(first+1)%n; // No fixed dock starves under a current-limited generator.
        var shared=line.stockrooms(l);
        // Two bays cannot draw a whole spindle charge against the same single
        // blank. Reserve admission from the live stock before drawing power.
        // Give paid bores priority; within each priority keep round-robin order.
        var admissions=new Batch(l);var ready=new ArrayList<Pair>();
        var unloading=new HashSet<BlockPos>();
        for(var bay:line.pairs){
            var fit=line.rimPorts.get(bay.seat);if(fit==null||unloading.contains(bay.seat))continue;
            var holder=ProcessBuffer.get(l,bay.seat,false);
            if(holder==null||!RimExchange.requested(l,fit,holder))continue;
            unloading.add(bay.seat);
            if(!stopped){
                int spent=RimExchange.unload(l,fit,holder,bay.table,bay.drive,Math.min(PowerWindow.LINE_J,line.loads.get(bay.drive)*RATE_J),s);
                if(spent>0&&!bay.drive.equals(core))freightJ.merge(bay.drive,spent,Integer::sum);
                if(holder.isRemoved()||controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
            }
        }
        var allocated=new HashSet<CutterMotion>(delivering);
        // Limit admission globally by this physical control's signed quantity,
        // not per fixture. If one article remains, only one cutter can charge.
        var tickets=new IdentityHashMap<Pair,ProcessBuffer>();
        var quotas=new IdentityHashMap<MachiningOrder,Map<Item,Integer>>();
        for(int pass=0;pass<4;pass++)for(int i=0;i<n;i++){
            var pair=line.pairs.get((first+i)%n);var bed=ProcessBuffer.get(l,pair.seat,false);
            if(bed==null||unloading.contains(pair.seat))continue;
            var guide=pair.guide;
            if(guide!=null&&!guide.serves(pair.seat)){
                if(pass==0)feedback(l,pair,PAUSED,bed.joules(),bed.joules()>=pair.firstCut()?2:1);
                if(pair.seat.equals(guide.target))guide.target=null;continue;
            }
            int priority=bed.joules()>0||bed.beamCount>0||bed.turn!=null&&bed.turn.engaged()?0:guide==null?2:pair.seat.equals(guide.target)?1:pair.seat.equals(guide.lastFinished)?3:2;
            if(priority!=pass || (guide!=null&&allocated.contains(guide)))continue;
            var zone=pair.drive.equals(core)?controller:ProcessBuffer.get(l,pair.drive,false);
            var reader=zone!=null&&zone.machiningOrder!=null?zone:controller;
            var paper=reader.machiningOrder;
            pair=pair.select(l,bed,paper,paper==null?Map.of():quotas.getOrDefault(paper,Map.of()),shared);
            int paid=bed.joules(),stage=paid>=pair.firstCut()?2:1;
            if((paid>0||bed.beamCount>0||bed.latheTail!=null||bed.turn!=null&&bed.turn.engaged()) && bed.machiningJob!=pair.job){
                // Leave this specific paid work on its fixture until the original
                // spindle type is refitted; never turn a partly bored bearing into a die.
                ProcessBuffer.signal(l,pair.seat,PAUSED,(bed.machiningJob+1)*4,false,0,
                    paid*100/(bed.machiningJob==BEAM?BeamRun.budget(Math.max(1,bed.beamCount)):cost(bed.machiningJob)));continue;
            }
            if(stopped||pair.between!=null&&(!pair.between.fits(pair.job)||!pair.between.clear(l,pair.job)||bed.latheTail!=null&&(!pair.between.end().equals(bed.latheTail)||CenterLathe.profileJob(pair.job)&&pair.between.marks()!=bed.latheMarks))){feedback(l,pair,PAUSED,paid,stage);continue;}
            if(paper!=null && paper.left(pair.product())<=quotas.getOrDefault(paper,Map.of()).getOrDefault(pair.product(),0)){
                feedback(l,pair,PAUSED,paid,stage);
                if(guide!=null&&pair.seat.equals(guide.target))guide.target=null;
                continue;
            }
            if(pair.job==WHEEL_RIM&&paid==0&&bed.turn!=null&&!bed.turn.hasRing&&paper!=null){
                var feeder=line.rimPorts.get(pair.seat);
                boolean imported=feeder!=null&&RimExchange.receive(l,feeder,bed,pair.table,s);
                if(bed.isRemoved()||controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                if(imported){
                    paid=bed.joules();stage=paid>=pair.firstCut()?2:1;
                }
            }
            int admitted=bill(admissions,pair,shared,stage==2);
            if(admitted==RUNNING){
                ready.add(pair);
                if(paper!=null){tickets.put(pair,reader);quotas.computeIfAbsent(paper,k->new IdentityHashMap<>()).merge(pair.product(),pair.quantity,Integer::sum);}
                if(guide!=null){allocated.add(guide);guide.target=pair.seat;}
            }else{
                feedback(l,pair,admitted,paid,stage);
                if(guide!=null && pair.seat.equals(guide.target))guide.target=null;
            }
        }
        // If an order is cancelled or its supply is removed, release the loan
        // for another factory. A partly cut piece stays on its own fixture.
        if(!stopped)for(var g:line.portalDrives.keySet())if(g.exchange&&!allocated.contains(g)){
            var h=ProcessBuffer.get(l,g.p,false);
            if(h!=null&&h.toolType>0&&!h.toolReturning){h.toolReturning=true;h.setChanged();}
        }
        var delivered=freightJ;
        for(var pair:ready){
            var bed=ProcessBuffer.get(l,pair.seat,false);
            if(bed==null)return;
            int paid=bed.joules(),stage=paid>=pair.firstCut()?2:1;
            int due=Math.min(RATE_J,pair.boundary(paid,stage)-paid);
            // Never add simulated watts or presell a shared conductor. Each physical
            // drive is an independently metered consumer on whichever line reaches it.
            int nameplate=Math.min(PowerWindow.LINE_J,line.loads.get(pair.drive)*RATE_J);
            if(pair.guide instanceof PortalTraverse g&&g.exchange){
                var h=ProcessBuffer.get(l,g.p,false);if(h==null)continue;
                int needed=ToolExchange.need(pair.job);
                if(h.toolType!=needed){
                    int used=ToolExchange.change(l,g,pair.drive,needed,nameplate,s);
                    if(used>0&&!pair.drive.equals(core))delivered.merge(pair.drive,used,Integer::sum);
                    if(controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                    feedback(l,pair,used>0?IDLE:PAUSED,paid,stage);continue;
                }
            }
            if(pair.guide instanceof PortalTraverse portal && portal.turret && pair.job!=JACKET){
                var holder=ProcessBuffer.get(l,portal.p,false);if(holder==null)continue;
                int goal=ToolExchange.need(pair.job)==1?0:TurretIndex.STEPS;
                if(holder.turretSteps!=goal){
                    int turned=TurretIndex.advance(l,holder,pair.drive,goal,nameplate,s);
                    if(!pair.drive.equals(core)&&turned>0)delivered.merge(pair.drive,turned,Integer::sum);
                    if(controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                    feedback(l,pair,turned>0?IDLE:UNPOWERED,paid,stage);continue;
                }
            }
            var contact=pair.contact(paid);
            if(pair.job==BEAM&&!pair.clamp.clear(l,contact,paid==0)){feedback(l,pair,PAUSED,paid,stage);continue;}
            if(pair.guide!=null && !pair.guide.docked(contact)){
                int moved=(pair.job==BEAM||pair.program!=null)?((PortalTraverse)pair.guide).followCut(l,pair.drive,contact,nameplate,s):
                        pair.guide.advance(l,pair.drive,contact,nameplate,s);
                if(!pair.drive.equals(core) && moved>0)delivered.merge(pair.drive,moved,Integer::sum);
                if(controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                feedback(l,pair,moved>0?IDLE:pair.guide.trackOccupied()?PAUSED:UNPOWERED,paid,stage);continue;
            }
            if(pair.guide!=null&&!pair.guide.ready(l,contact)){feedback(l,pair,PAUSED,paid,stage);continue;}
            if(TurnWork.job(pair.job)){
                var ring=bed.turn;int goal=TurnWork.at(pair.job,paid);
                if(ring==null||!ring.fits(pair.table)){feedback(l,pair,PAUSED,paid,stage);continue;}
                if(ring.step!=goal){
                    int moved=ring.advance(l,bed,pair.table,pair.drive,goal,nameplate,s);
                    if(moved>0){bed.machiningJob=pair.job;bed.setChanged();}
                    if(!pair.drive.equals(core)&&moved>0)delivered.merge(pair.drive,moved,Integer::sum);
                    if(bed.isRemoved()||controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                    feedback(l,pair,moved>0?IDLE:ring.blocked()!=null?PAUSED:UNPOWERED,paid,stage);continue;
                }
            }
            if(pair.job==WHEEL_RIM&&!bed.turn.hasRing){
                var stock=new Batch(l);
                if(!move(stock,pair.inlet,line.stockrooms(l),TurnWork.forgedRing(),-1)){feedback(l,pair,NO_STOCK,paid,stage);continue;}
                // Ownership moves before comparators observe the source becoming empty.
                bed.turn.hasRing=true;bed.turn.lock(pair.table);bed.machiningJob=WHEEL_RIM;bed.setChanged();stock.release();
                if(bed.isRemoved()||controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                bed.portalChanged();
            }
            if(pair.between!=null&&bed.latheTail==null){
                var stock=new Batch(l);if(!blank(stock,pair,line.stockrooms(l),CenterLathe.blank(pair.job),CenterLathe.pieces(pair.job))){feedback(l,pair,NO_STOCK,paid,stage);continue;}
                bed.machiningJob=pair.job;bed.latheTail=pair.between.end();bed.latheMarks=pair.between.marks();bed.latheRests=pair.between.rests();bed.setChanged();stock.release();
                if(bed.isRemoved()||controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;bed.portalChanged();
            }
            if(pair.job==BEAM&&!holdsStock(pair,bed)){
                var stock=new Batch(l);
                if(!takeSteel(stock,pair,line.stockrooms(l))){feedback(l,pair,NO_STOCK,paid,stage);continue;}
                // Both the bed and the input chests have committed before any
                // comparator can observe this batch. Never withdraw again on restart.
                bed.machiningJob=BEAM;bed.beamCount=pair.quantity;bed.beamEnd=pair.clamp.stop();
                bed.setChanged();stock.release();
                if(bed.isRemoved()||controller.isRemoved()||VoxelPlant.read(l,core)!=s)return;
                bed.portalChanged();
            }
            int add=due<=0?0:PowerCableBlock.transfer(l,pair.drive,null,due,nameplate,true);
            if(bed.isRemoved())return;
            if(add>0){bed.machiningJob=pair.job;
                if(TurnWork.job(pair.job))bed.turn.lock(pair.table);
                if(pair.between!=null)bed.latheRests=pair.between.rests();
                if(pair.job==WHEEL_RIM)bed.turn.cut(paid,paid+add,l.getGameTime());
                if(pair.program!=null){bed.drillPath=pair.program;if(!contact.equals(pair.seat))DrillJig.contact(l,contact);}
                paid+=add;bed.store(paid); if(!pair.drive.equals(core))delivered.merge(pair.drive,add,Integer::sum);}
            // Energy delivery can synchronously change the shape, ports, or pause signal.
            if(controller.isRemoved()||VoxelPlant.read(l,core)!=s||l.hasNeighborSignal(core))return;
            if(paid<pair.budget()){feedback(l,pair,add>0?RUNNING:UNPOWERED,paid,stage);continue;}
            if(TurnWork.job(pair.job)&&bed.turn.step!=0){feedback(l,pair,IDLE,paid,stage);continue;}
            var actual=new Batch(l);int answer=bill(actual,pair,line.stockrooms(l),true);
            if(answer!=RUNNING){feedback(l,pair,answer,paid,stage);continue;}
            var reader=tickets.get(pair);
            if(reader!=null&&(reader.isRemoved()||reader.machiningOrder==null||reader.machiningOrder.left(pair.product())<pair.quantity))continue;
            if(TurnWork.job(pair.job))bed.turn.clear();
            bed.store(paid-pair.budget());bed.drillPath=null;bed.latheTail=null;bed.machiningJob=BEARING;bed.beamCount=0;bed.beamEnd=null;
            // Capture the receipt immediately before the witnessed stock transfer.
            // Notify comparators afterwards: callbacks see both stock and counts.
            if(reader!=null){for(int i=0;i<pair.quantity;i++)reader.machiningOrder.note(pair.product());reader.setChanged();}
            if(pair.guide!=null){pair.guide.lastFinished=pair.seat;pair.guide.target=null;}
            if(pair.guide instanceof PortalTraverse g&&g.exchange){
                var h=ProcessBuffer.get(l,g.p,false);if(h!=null&&h.toolType>0){h.toolReturning=true;h.setChanged();}
            }
            actual.release();
            if((pair.job==BEAM||pair.between!=null)&&!bed.isRemoved())bed.portalChanged();
            if(reader!=null)MachiningOrder.changed(reader);
            if(!bed.isRemoved()){
                WorkshopMeter.observe(bed,l.getGameTime(),pair.product(),pair.quantity,true);
                feedback(l,pair,RUNNING,pair.budget(),3);
                if(pair.product()==PRECISION_BEARING.get())PlantMilestone.BEARING.earn(l);
            }
        }
        for(var bank:line.loads.entrySet()) if(!bank.getKey().equals(core))
            MachiningDriveBlock.receipt(l,bank.getKey(),delivered.getOrDefault(bank.getKey(),0),bank.getValue());
    }
    private FormedBoring(){}
}
