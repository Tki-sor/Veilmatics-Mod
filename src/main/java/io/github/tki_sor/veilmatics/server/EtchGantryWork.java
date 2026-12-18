package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import com.mojang.serialization.Codec;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/// Paid work belongs to a unique clamp and the placed track that loaded it.
final class EtchGantryWork {
    private static final int LIMIT=8;
    private static final int MOVE_TICKS=PowerWindow.TICKS;
    private static final int STEP_HORIZONTAL_J=EtchGantryPlan.CARRIAGE_SPAN_J,STEP_LIFT_J=EtchGantryPlan.CARRIAGE_VERTICAL_J;
    private static final int ETCH_J=Electrical.ELECTROLYSIS_J;
    private final Map<BlockPos,Job> jobs=new LinkedHashMap<>();
    private final Map<ClearStep,PlantEnvelope.Plan> nextSteps=new HashMap<>();
    private final Map<BlockPos,PlantEnvelope.Conflict> stopped=new HashMap<>();
    private VoxelPlant.Snapshot cachedShape;
    private EtchGantryPlan activeLayout;
    private List<EtchingGallery.Station> wet=List.of();
    private Map<BlockPos,EtchingGallery.Station> wetByBath=Map.of();
    private final Map<BlockPos,EtchGantryPlan.Route> verifiedRoutes=new HashMap<>();
    private static final Codec<List<BlockPos>> TRACK=BlockPos.CODEC.listOf();
    private int turn;

    enum Phase { FEED, IN, LOWER, ETCH, RAISE, OUT, RELEASE, RETURN_OUT, RETURN_IN, DRAIN }
    private static final class Job {
        final long signature;
        EtchGantryPlan.Route original;
        Phase phase=Phase.FEED;
        int copper, shard, leg;
        boolean ingot, processed;
        long next;
        Vec3 from,to;
        Job(long signature){this.signature=signature;}
        int visibleItem(){return processed?2:shard>0?1:copper>0?(ingot?3:4):0;}
    }
    record ClampView(BlockPos bath,int phase,int item,Vec3 from,Vec3 to,long until,int duration){}
    private record ClearStep(BlockPos bath,Vec3 from,Vec3 to){}

    boolean tick(ServerLevel level,VoxelPlant.Snapshot shape,EtchGantryPlan plan,
                 List<EtchingGallery.Station> eligible,EtchingGallery host){
        if(shape!=cachedShape||plan!=activeLayout){
            cachedShape=shape;activeLayout=plan;nextSteps.clear();verifiedRoutes.clear();stopped.clear();
            wet=eligible.stream().filter(s->!s.press()).toList();
            var index=new HashMap<BlockPos,EtchingGallery.Station>();
            for(var s:wet)index.put(s.bench(),s);
            wetByBath=Map.copyOf(index);
            // A paid last return stroke may finish at the very same tick
            // as rebuilding. Nothing is aboard; retire only that empty arm.
            jobs.entrySet().removeIf(e->{
                var j=e.getValue();
                return j.phase==Phase.RETURN_IN&&j.original!=null&&j.leg+1==j.original.inward().size()
                    &&!j.processed&&j.shard==0&&j.copper==0;
            });
            for(var e:jobs.entrySet()){
                var old=e.getValue();var same=plan.routes().get(e.getKey());
                if(old.original==null&&same!=null&&same.signature()==old.signature)old.original=same;
                if(old.original!=null&&plan.stillOpen(old.original))verifiedRoutes.put(e.getKey(),old.original);
            }
        }
        if(!plan.hasRails())return false;
        int start=wet.isEmpty()?0:Math.floorMod(turn,wet.size());
        for(int i=0;i<wet.size()&&jobs.size()<LIMIT;i++){
            int slot=(start+i)%wet.size();var s=wet.get(slot);var route=plan.routes().get(s.bench());
            if(route!=null&&!jobs.containsKey(s.bench())&&!busy(route)&&host.canWetStroke(s.bench())
                    &&!SignalLanes.held(level,s.terminal())&&grid(level,s,STEP_LIFT_J)
                    &&host.hasGuideInput(level,shape,route)
                    &&clear(level,shape,s.bench(),at(route.intake().above()),EtchGantryClearance.pickup(route.intake()))){
                var job=new Job(route.signature());job.original=route;
                jobs.put(s.bench(),job);verifiedRoutes.put(s.bench(),route);
                // A shared rail is busy for several work windows. Respect
                // its real next bay instead of rotating the queue while blocked.
                turn=(slot+1)%wet.size();
            }
        }
        boolean changed=false;
        var it=jobs.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();var bath=entry.getKey();var job=entry.getValue();var route=verifiedRoutes.get(bath);var station=wetByBath.get(bath);
            if(route==null||station==null||route.signature()!=job.signature||job.next>level.getGameTime())continue;
            var terminal=station.terminal();
            var powered=PowerCableBlock.loaded(level,terminal);
            if(powered==null||!(powered.getBlock() instanceof EtchingPart.Electrode)
                    ||SignalLanes.held(level,terminal))continue;
            switch(job.phase){
                case FEED -> {
                    var pickup=at(route.intake().above());var seat=EtchGantryClearance.pickup(route.intake());
                    if(job.leg==0){
                        if(move(level,shape,station,job,pickup,seat)){job.leg=1;changed=true;}
                        continue;
                    }
                    if(job.leg==2){
                        if(move(level,shape,station,job,seat,pickup)){job.leg=0;job.phase=Phase.IN;changed=true;}
                        continue;
                    }
                    if(!grid(level,station,STEP_HORIZONTAL_J)||!clear(level,shape,route.bath(),seat,seat))continue;
                    if(job.copper<(job.ingot?1:9)){
                        if(job.copper==0&&host.takeGuideInput(level,shape,route,EtchingGallery.WetInput.INGOT,1)){job.ingot=true;job.copper=1;changed=true;}
                        else if(host.takeGuideInput(level,shape,route,EtchingGallery.WetInput.COPPER,1)){job.copper++;changed=true;}
                    }
                    if(job.shard==0&&host.takeGuideInput(level,shape,route,EtchingGallery.WetInput.SHARD,1)){job.shard=1;changed=true;}
                    if(job.shard==1&&job.copper==(job.ingot?1:9)){job.leg=2;changed=true;}
                }
                case IN -> {
                    if(job.leg+1==route.inward().size()){job.phase=Phase.LOWER;job.leg=0;changed=true;}
                    else if(railStep(level,shape,station,job,route.inward()))changed=true;
                }
                case LOWER -> {
                    if(host.canWetStroke(bath)&&move(level,shape,station,job,at(bath.above()),dip(bath))){
                        job.phase=Phase.ETCH;changed=true;
                    }
                }
                case ETCH -> {
                    if(!host.canWetStroke(bath)||!clear(level,shape,bath,dip(bath),dip(bath)))continue;
                    if(GridWork.advance(level,terminal,powered,ETCH_J,Electrical.workshopTicks(false))==GridWork.READY
                            &&host.completeWetStroke(level,shape,bath)){
                        GridWork.spend(level,terminal,powered,ETCH_J);
                        job.copper=0;job.shard=0;job.processed=true;job.phase=Phase.RAISE;
                        job.from=job.to=dip(bath);job.next=level.getGameTime()+MOVE_TICKS;
                        EtchingPart.Electrode.show(level,terminal,4);changed=true;
                    }else{
                        EtchingPart.Electrode.show(level,terminal,Math.clamp(EnergyBuffer.storedJ(level,terminal,powered)*4/ETCH_J,0,3));
                    }
                }
                case RAISE -> {
                    if(move(level,shape,station,job,dip(bath),at(bath.above()))){
                        job.phase=Phase.DRAIN;job.leg=0;changed=true;
                    }
                }
                case DRAIN -> {
                    // An actual wet load waits above its own bath. This does
                    // not spend another batch of rinse, electricity or stock.
                    job.phase=Phase.OUT;job.from=job.to=at(bath.above());
                    job.next=level.getGameTime()+MOVE_TICKS;changed=true;
                }
                case OUT -> {
                    if(job.leg+1==route.outward().size()){job.phase=Phase.RELEASE;job.leg=0;changed=true;}
                    else if(railStep(level,shape,station,job,route.outward()))changed=true;
                }
                case RELEASE -> {
                    var dock=at(route.output().above());var tray=EtchGantryClearance.release(route.output());
                    if(job.leg==0){
                        if(move(level,shape,station,job,dock,tray)){job.leg=1;changed=true;}
                    }else if(job.leg==1){
                        if(clear(level,shape,bath,tray,tray)&&host.unloadGantry(level,shape,station,route)){
                            job.processed=false;job.leg=2;changed=true;
                            EtchingPart.Electrode.show(level,terminal,0);
                        }
                    }else if(move(level,shape,station,job,tray,dock)){
                        job.leg=0;job.phase=Phase.RETURN_OUT;changed=true;
                    }
                }
                case RETURN_OUT -> {
                    if(job.leg+1==route.outward().size()){job.phase=Phase.RETURN_IN;job.leg=0;changed=true;}
                    else if(railStep(level,shape,station,job,route.outward().reversed()))changed=true;
                }
                case RETURN_IN -> {
                    if(job.leg+1==route.inward().size()){it.remove();verifiedRoutes.remove(bath);stopped.remove(bath);changed=true;}
                    else if(railStep(level,shape,station,job,route.inward().reversed()))changed=true;
                }
            }
        }
        return changed;
    }

    private boolean busy(EtchGantryPlan.Route route){
        for(var other:verifiedRoutes.values())if(route.shares(other))return true;
        // A cut branch can leave a loaded clamp on a surviving common rail.
        // Do not dispatch another machine through its paid physical seat.
        for(var e:jobs.entrySet()){
            var j=e.getValue();
            if(!verifiedRoutes.containsKey(e.getKey())&&j.to!=null&&j.visibleItem()!=0
                    &&route.footprint().contains(EtchGantryPlan.supportAt(j.to)))return true;
        }
        return false;
    }

    private static boolean grid(ServerLevel l,EtchingGallery.Station station,int watts){
        var p=station.terminal();var state=PowerCableBlock.loaded(l,p);
        return state!=null&&GridWork.available(l,p,state,watts,PowerWindow.TICKS);
    }
    private static Vec3 at(BlockPos rail){return EtchGantryPlan.railCenter(rail);}
    private static Vec3 dip(BlockPos bath){return EtchGantryPlan.dipPoint(bath);}

    private boolean railStep(ServerLevel l,VoxelPlant.Snapshot shape,EtchingGallery.Station station,Job job,List<BlockPos> track){
        if(job.leg<0||job.leg+1>=track.size())return false;
        if(!move(l,shape,station,job,at(track.get(job.leg)),at(track.get(job.leg+1))))return false;
        job.leg++;
        return true;
    }

    private boolean move(ServerLevel l,VoxelPlant.Snapshot shape,EtchingGallery.Station station,Job job,Vec3 from,Vec3 to){
        if(!clear(l,shape,station.bench(),from,to)||VoxelPlant.read(l,station.bench())!=shape)return false;
        int cost=from.y!=to.y?STEP_LIFT_J:STEP_HORIZONTAL_J;
        var p=station.terminal();var state=PowerCableBlock.loaded(l,p);
        if(state==null||GridWork.pulse(l,p,state,cost,cost)!=GridWork.READY)return false;
        GridWork.spend(l,p,state,cost);
        job.next=l.getGameTime()+MOVE_TICKS;job.from=from;job.to=to;
        return true;
    }

    private boolean clear(ServerLevel level,VoxelPlant.Snapshot shape,BlockPos bath,Vec3 from,Vec3 to){
        if(nextSteps.size()>128)nextSteps.clear();
        var key=new ClearStep(bath,from,to);
        var planned=nextSteps.computeIfAbsent(key,k->EtchGantryClearance.step(shape,from,to));
        var conflict=planned.checkActive(level,EtchGantryClearance.CLAMP);
        if(conflict==null)stopped.remove(bath);else stopped.put(bath,conflict);
        return conflict==null;
    }

    java.util.Optional<PlantEnvelope.Conflict> observedObstacle(){
        return stopped.values().stream().sorted(java.util.Comparator.comparingLong(v->v.pos().asLong())).findFirst();
    }
    boolean holdsWorkOnBrokenRoute(){return jobs.keySet().stream().anyMatch(p->!verifiedRoutes.containsKey(p));}
    int loadedClamps(){return jobs.size();}
    boolean awaitsOutlet(){return jobs.values().stream().anyMatch(j->j.phase==Phase.RELEASE&&j.leg==1&&j.processed);}
    java.util.Optional<BlockPos> dryBath(EtchingGallery host){
        return jobs.entrySet().stream().filter(e->(e.getValue().phase==Phase.LOWER||e.getValue().phase==Phase.ETCH)
                &&!host.canWetStroke(e.getKey())).map(Map.Entry::getKey).findFirst();
    }
    boolean awaitsWater(){return jobs.values().stream().anyMatch(j->j.phase==Phase.LOWER||j.phase==Phase.ETCH);}

    List<ClampView> view(EtchGantryPlan layout,long now){
        var out=new ArrayList<ClampView>();
        for(var e:jobs.entrySet()){
            var job=e.getValue();var path=verifiedRoutes.get(e.getKey());
            if(path==null||path.signature()!=job.signature||(layout!=activeLayout&&!layout.stillOpen(path))){
                // The old rail may have been broken elsewhere. A real held
                // wafer remains visible and recoverable at the paid stop; do
                // not display a suspended load if its own support is gone.
                if(job.to!=null&&job.visibleItem()!=0&&layout.installed().contains(EtchGantryPlan.supportAt(job.to))){
                    var from=job.next>now&&job.from!=null?job.from:job.to;
                    out.add(new ClampView(e.getKey(),job.phase.ordinal(),job.visibleItem(),from,job.to,job.next,MOVE_TICKS));
                }
                continue;
            }
            var place=job.to==null?at(path.intake().above()):job.to;
            var from=job.next>now&&job.from!=null?job.from:place;
            out.add(new ClampView(e.getKey(),job.phase.ordinal(),job.visibleItem(),from,place,job.next,MOVE_TICKS));
        }
        if(out.size()<LIMIT){
            var selected=new ArrayList<EtchGantryPlan.Route>();
            layout.routes().values().stream().sorted(java.util.Comparator.comparingLong(r->r.bath().asLong())).forEach(path->{
                if(out.size()>=LIMIT||jobs.containsKey(path.bath())||busy(path)||selected.stream().anyMatch(path::shares))return;
                selected.add(path);
                var parked=at(path.intake().above());
                out.add(new ClampView(path.bath(),Phase.FEED.ordinal(),0,parked,parked,now,1));
            });
        }
        return List.copyOf(out);
    }

    void save(ValueOutput root){
        if(turn>0)root.putInt("wet_gantry_turn",turn);
        if(jobs.isEmpty())return;
        var list=root.childrenList("wet_gantry_loads");
        for(var e:jobs.entrySet()){
            var j=e.getValue();var o=list.addChild();
            o.putLong("bench",e.getKey().asLong());o.putLong("route",j.signature);
            o.putInt("phase",j.phase.ordinal());o.putInt("leg",j.leg);
            o.putInt("copper",j.copper);o.putInt("shard",j.shard);o.putBoolean("ingot",j.ingot);
            o.putBoolean("processed",j.processed);o.putLong("next",j.next);
            if(j.original!=null){
                o.putLong("route_stock",j.original.intake().asLong());o.putLong("route_out",j.original.output().asLong());
                o.store("route_in",TRACK,j.original.inward());o.store("route_return",TRACK,j.original.outward());
            }
            if(j.to!=null){o.putIntArray("to",pack(j.to));o.putIntArray("from",pack(j.from));}
        }
    }

    void load(ValueInput root){
        jobs.clear();verifiedRoutes.clear();activeLayout=null;turn=Math.clamp(root.getIntOr("wet_gantry_turn",0),0,VoxelPlant.PART_LIMIT);
        for(var i:root.childrenListOrEmpty("wet_gantry_loads")){
            if(jobs.size()==LIMIT)break;
            var b=BlockPos.of(i.getLongOr("bench",0));var j=new Job(i.getLongOr("route",0));
            j.phase=Phase.values()[Math.clamp(i.getIntOr("phase",0),0,Phase.values().length-1)];
            j.leg=Math.clamp(i.getIntOr("leg",0),0,VoxelPlant.PART_LIMIT);
            j.ingot=i.getBooleanOr("ingot",false);j.copper=Math.clamp(i.getIntOr("copper",0),0,j.ingot?1:9);
            j.shard=Math.clamp(i.getIntOr("shard",0),0,1);j.processed=i.getBooleanOr("processed",false);
            j.next=i.getLongOr("next",0);j.to=i.getIntArray("to").map(EtchGantryWork::unpack).orElse(null);
            j.from=i.getIntArray("from").map(EtchGantryWork::unpack).orElse(j.to);
            var inward=i.read("route_in",TRACK).orElse(List.of());var outbound=i.read("route_return",TRACK).orElse(List.of());
            if(!inward.isEmpty()&&!outbound.isEmpty()&&inward.size()<=VoxelPlant.PART_LIMIT&&outbound.size()<=VoxelPlant.PART_LIMIT){
                var stock=BlockPos.of(i.getLongOr("route_stock",0));var sink=BlockPos.of(i.getLongOr("route_out",0));
                j.original=new EtchGantryPlan.Route(stock,b,sink,inward,outbound,j.signature);
            }
            jobs.put(b,j);
        }
    }

    /// Maintenance reaches the held load on the real stationary clamp.
    /// Nothing can be collected remotely from the bank or controller.
    boolean recoverAt(ServerLevel l,BlockPos rail,boolean stoppedByControl){
        var cursor=jobs.entrySet().iterator();
        while(cursor.hasNext()){
            var entry=cursor.next();var j=entry.getValue();
            if((!stoppedByControl&&verifiedRoutes.containsKey(entry.getKey()))||j.to==null
                    ||j.next>l.getGameTime()||(!j.processed&&j.copper==0&&j.shard==0))continue;
            var parked=BlockPos.containing(j.to);
            if(!rail.equals(EtchGantryPlan.supportAt(j.to)))continue;
            cursor.remove();verifiedRoutes.remove(entry.getKey());stopped.remove(entry.getKey());
            dropLoad(l,parked,j);
            return true;
        }
        return false;
    }

    void drop(ServerLevel l,BlockPos housing){
        for(var j:jobs.values())dropLoad(l,housing,j);
        jobs.clear();verifiedRoutes.clear();stopped.clear();
    }
    private static void dropLoad(ServerLevel l,BlockPos location,Job j){
        if(j.processed){
            Block.popResource(l,location,new ItemStack(ContentRegistry.ETCHED_CRYSTAL.get()));
            Block.popResource(l,location,new ItemStack(Items.COPPER_NUGGET));
        }else{
            if(j.copper>0)Block.popResource(l,location,new ItemStack(j.ingot?Items.COPPER_INGOT:Items.COPPER_NUGGET,j.copper));
            if(j.shard>0)Block.popResource(l,location,new ItemStack(Items.AMETHYST_SHARD,j.shard));
        }
    }

    private static int[] pack(Vec3 p){return new int[]{(int)Math.round(p.x*32),(int)Math.round(p.y*32),(int)Math.round(p.z*32)};}
    private static Vec3 unpack(int[] p){return p.length!=3?Vec3.ZERO:new Vec3(p[0]/32.,p[1]/32.,p[2]/32.);}
}
