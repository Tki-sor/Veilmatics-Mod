package io.github.tki_sor.veilmatics.server;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Plans only retain block positions and stock summaries, not world/entity references.
/// The shell is resolved on structural change; a player moving one stack updates one bay's index.
final class WarehouseDispatch {
    static final int PERIOD=10, WORK=240;
    private static final int MAX_SHUTTLES=8;
    private static final Map<EnergyBuffer,Run> PLANTS=new WeakHashMap<>();
    private record Stamp(List<BlockPos> route,WarehouseRails.@Nullable Aisle aisle){}
    private record Summary(Set<Item> items,Map<Item,Integer> plain,boolean vacancy,int occupied){}
    private record Slot(Container bin,int index) {
        ItemStack contents(){return bin.getItem(index);}
        void change(ItemStack next){bin.setItem(index,next);}
    }
    private static final class Run {
        final VoxelPlant.Snapshot shape;
        final List<BlockPos> gates=new ArrayList<>();
        final Set<BlockPos> bays=new TreeSet<>();
        final Set<BlockPos> nonempty=new LinkedHashSet<>();
        final Set<BlockPos> open=new LinkedHashSet<>();
        final Map<BlockPos,Summary> summary=new HashMap<>();
        final Map<Item,LinkedHashSet<BlockPos>> classes=new HashMap<>();
        final Map<Item,Integer> balances=new HashMap<>();
        final int workers;
        final WarehouseRails rails;
        final Map<BlockPos,Stamp> checked=new HashMap<>();
        int occupied,cursor;
        long ran=Long.MIN_VALUE;
        Run(ServerLevel l,VoxelPlant.Snapshot shape){
            this.shape=shape;
            int shuttles=1;
            for(var p:new TreeSet<>(shape.parts().keySet())){
                var cell=shape.parts().get(p);
                if(cell.role().equals(WarehouseBlock.STORAGE))bays.add(p);
                if(cell.role().equals(WarehouseBlock.GATE)&&cell.exposed(cell.state().getValue(WarehouseBlock.Port.FACING)))gates.add(p);
                if(cell.role().equals(WarehouseBlock.DRIVE)){
                    for(var d:Direction.values()){
                        var shelf=shape.parts().get(p.relative(d));
                        if(shelf!=null&&shelf.role().equals(WarehouseBlock.STORAGE)){shuttles++;break;}
                    }
                }
            }
            workers=Math.min(MAX_SHUTTLES,shuttles);
            rails=new WarehouseRails(shape);
            for(var p:bays)if(TransportBlockEntity.present(l,p) instanceof WarehouseStock rack)index(rack);
        }
        WarehouseRails.@Nullable Aisle confirmed(BlockPos gate,List<BlockPos> path){
            // Topology is immutable for this Run; only new trips or a rebuilt
            // body need to walk their route again.
            var previous=checked.get(gate);
            if(previous!=null&&previous.route()==path)return previous.aisle();
            var next=rails.aisle(path);
            checked.put(gate,new Stamp(path,next));
            return next;
        }
        void index(WarehouseStock rack){
            var p=rack.getBlockPos();
            if(!bays.contains(p))return;
            var categories=new HashSet<Item>();
            var plain=new HashMap<Item,Integer>();
            int used=0;
            for(int i=0;i<rack.getContainerSize();i++){
                var stack=rack.getItem(i);
                if(stack.isEmpty())continue;
                categories.add(stack.getItem());used++;
                if(stack.isComponentsPatchEmpty())plain.merge(stack.getItem(),stack.getCount(),Integer::sum);
            }
            var next=new Summary(categories,plain,used<rack.getContainerSize(),used);
            var old=summary.put(p,next);
            if(next.equals(old))return;
            if(old!=null)old.plain().forEach((item,count)->balances.computeIfPresent(item,(id,total)->total<=count?null:total-count));
            for(var line:plain.entrySet())balances.merge(line.getKey(),line.getValue(),Integer::sum);
            occupied+=used-(old==null?0:old.occupied());
            if(next.vacancy())open.add(p);else open.remove(p);
            if(used>0)nonempty.add(p);else nonempty.remove(p);
            if(old!=null) for(var item:old.items())if(!categories.contains(item)){
                var group=classes.get(item);
                if(group!=null&&group.remove(p)&&group.isEmpty())classes.remove(item);
            }
            for(var item:categories)classes.computeIfAbsent(item,i->new LinkedHashSet<>()).add(p);
        }
        @Nullable Slot stock(ServerLevel l,Item item){return stock(l,item,p->true);}
        @Nullable Slot stock(ServerLevel l,Item item,Predicate<BlockPos> reach){return stock(l,item,reach,false);}
        @Nullable Slot stock(ServerLevel l,Item item,Predicate<BlockPos> reach,boolean loose){
            var candidates=item==Items.AIR?nonempty:classes.get(item);
            if(candidates==null)return null;
            for(var p:candidates)if(reach.test(p)&&TransportBlockEntity.present(l,p) instanceof WarehouseStock rack&&TransportBlockEntity.available(l,p)){
                var read=take(rack,item,loose);if(read!=null)return read;
            }
            return null;
        }
        @Nullable Slot room(ServerLevel l,ItemStack one){return room(l,one,p->true);}
        @Nullable Slot room(ServerLevel l,ItemStack one,Predicate<BlockPos> reach){
            var group=classes.get(one.getItem());
            if(group!=null)for(var p:group) if(reach.test(p)&&TransportBlockEntity.present(l,p) instanceof WarehouseStock rack&&TransportBlockEntity.available(l,p)){
                var write=fit(rack,one,false);if(write!=null)return write;
            }
            for(var p:open)if(reach.test(p)&&TransportBlockEntity.present(l,p) instanceof WarehouseStock rack&&TransportBlockEntity.available(l,p)){
                var write=fit(rack,one,true);if(write!=null)return write;
            }
            return null;
        }
    }

    static void expire(ServerLevel l,BlockPos p){
        if(TransportBlockEntity.present(l,p) instanceof EnergyBuffer core)PLANTS.remove(core);
    }

    static void updateStock(ServerLevel l,WarehouseStock bay){
        var p=bay.getBlockPos();
        if(!bay.getBlockState().getValue(VoxelPlantBlock.FORMED))return;
        var shape=VoxelPlant.read(l,p);
        if(shape.formed()&&shape.core()!=null&&TransportBlockEntity.present(l,shape.core()) instanceof EnergyBuffer core){
            var run=PLANTS.get(core);
            if(run!=null&&run.shape==shape)run.index(bay);
            wake(l,p);
        }
    }

    static void wake(ServerLevel l,BlockPos p){
        var shape=VoxelPlant.read(l,p);
        if(shape.formed()&&shape.core()!=null&&TransportBlockEntity.available(l,shape.core())
                &&l.getBlockState(shape.core()).getBlock() instanceof WarehouseBlock.Controller core)
            l.scheduleTick(shape.core(),core,1);
    }

    static VoxelPlant.@Nullable Part mouth(ServerLevel l,WarehouseGate gate,Direction side,boolean out){
        var pos=gate.getBlockPos();
        var state=gate.getBlockState();
        if(gate.isRemoved()||TransportBlockEntity.present(l,pos)!=gate||!TransportBlockEntity.available(l,pos)
                ||state!=l.getBlockState(pos)||!(state.getBlock() instanceof WarehouseBlock.Port)
                ||state.getValue(WarehouseBlock.Port.OUTLET)!=out||state.getValue(WarehouseBlock.Port.FACING)!=side
                ||SignalLanes.held(l,pos))return null;
        var formed=VoxelPlant.read(l,pos);
        var part=formed.formed()?formed.parts().get(pos):null;
        return part!=null&&part.exposed(side)?part:null;
    }

    private static @Nullable Slot take(Container store,Item kind){return take(store,kind,false);}
    private static @Nullable Slot take(Container store,Item kind,boolean loose){
        for(int i=0;i<store.getContainerSize();i++){
            var item=store.getItem(i);
            if(loose?WarehouseRailBridge.plain(item,kind):!item.isEmpty()&&(kind==Items.AIR||item.is(kind)))
                return new Slot(store,i);
        }
        return null;
    }

    private static @Nullable Slot fit(Container store,ItemStack cargo,boolean vacancy){
        int open=-1;
        for(int i=0;i<store.getContainerSize();i++){
            if(!store.canPlaceItem(i,cargo))continue;
            var item=store.getItem(i);
            if(item.isEmpty()){if(open<0)open=i;}
            else if(ItemStack.isSameItemSameComponents(item,cargo)&&item.getCount()<store.getMaxStackSize(item))return new Slot(store,i);
        }
        return vacancy&&open>=0?new Slot(store,open):null;
    }

    /// Project paid and already-quoted parcels into this one real shelf,
    /// using the exact same compatible-stack-first rule as arrival. The
    /// projection never becomes stock, leaves NBT alone and only exists
    /// during a window containing actual work. Components are not fungible.
    private static boolean roomAfterTransit(Container shelf,List<ItemStack> inbound,ItemStack next){
        var simulated=new HashMap<Integer,ItemStack>();
        for(var parcel:inbound)if(!reserveShelf(shelf,simulated,parcel))return false;
        return reserveShelf(shelf,simulated,next);
    }

    private static boolean reserveShelf(Container shelf,Map<Integer,ItemStack> counts,ItemStack parcel){
        int free=-1;
        for(int i=0;i<shelf.getContainerSize();i++){
            if(!shelf.canPlaceItem(i,parcel))continue;
            var existing=counts.get(i);
            if(existing==null)existing=shelf.getItem(i);
            if(existing.isEmpty()){if(free<0)free=i;}
            else if(ItemStack.isSameItemSameComponents(existing,parcel)&&existing.getCount()<shelf.getMaxStackSize(existing)){
                counts.put(i,existing.copyWithCount(existing.getCount()+1));
                return true;
            }
        }
        if(free<0)return false;
        counts.put(free,parcel.copyWithCount(1));
        return true;
    }

    private static boolean pull(ServerLevel l,WarehouseGate port,Direction side){
        if(!port.empty())return false;
        var source=MechanicalPressBlock.inventory(l,port.getBlockPos().relative(side));
        var slot=source==null?null:take(source,port.sample());
        if(slot==null)return false;
        var had=slot.contents();
        port.park(had.copyWithCount(1));
        slot.change(had.copyWithCount(had.getCount()-1));
        return true;
    }

    private static boolean eject(ServerLevel l,WarehouseGate port,Direction side){
        if(port.empty()||port.journey()!=null||!port.allows(port.offer()))return false;
        var p=port.getBlockPos();var dest=p.relative(side);var one=port.offer();
        var entity=TransportBlockEntity.present(l,dest);
        if(entity instanceof TransportBlockEntity line&&line.receiveWarehouse(l,port,side,one,false)){
            port.park(ItemStack.EMPTY);
            if(line.receiveWarehouse(l,port,side,one,true))return true;
            port.park(one);
            return false;
        }
        var stock=MechanicalPressBlock.inventory(l,dest);
        if(stock==null)return false;
        var slot=fit(stock,one,true);
        if(slot==null)return false;
        port.park(ItemStack.EMPTY);
        slot.change(one.copyWithCount(slot.contents().getCount()+1));
        return true;
    }

    private static @Nullable Slot ready(ServerLevel l,Run r,WarehouseGate gate,boolean output){
        if(gate.journey()!=null)return null;
        return output?(gate.empty()?r.stock(l,gate.sample()):null)
                : !gate.empty()&&gate.allows(gate.offer())?r.room(l,gate.offer()):null;
    }

    private record Visit(WarehouseGate gate,Direction side,boolean output,int index){}
    private static Run cached(ServerLevel l,EnergyBuffer core,VoxelPlant.Snapshot body){
        var r=PLANTS.get(core);
        if(r==null||r.shape!=body){r=new Run(l,body);PLANTS.put(core,r);}
        return r;
    }

    static void run(ServerLevel l,BlockPos p,WarehouseBlock.Controller block){
        var shape=VoxelPlant.read(l,p);
        if(!shape.formed()||!p.equals(shape.core())||!owns(shape)
                ||!(TransportBlockEntity.present(l,p) instanceof EnergyBuffer core))return;
        var r=cached(l,core,shape);
        var now=l.getGameTime();
        // A belt arrival may wake a quiet station. It cannot create another
        // energy/throughput window during the same scheduling interval.
        if(r.ran!=Long.MIN_VALUE && now-r.ran<PERIOD){l.scheduleTick(p,block,PERIOD-(int)(now-r.ran));return;}
        r.ran=now;
        if(r.rails.installed){runRails(l,p,block,core,r,now);return;}
        for(var at:r.gates)if(TransportBlockEntity.present(l,at) instanceof WarehouseGate gate&&gate.journey()!=null)gate.hide();
        boolean stopped=SignalLanes.held(l,p);
        boolean live=false;
        var dispatch=new ArrayList<Visit>();
        if(!stopped){
            var length=r.gates.size();
            for(int i=0;i<length;i++){
                int index=Math.floorMod(r.cursor+i,length);
                var port=r.gates.get(index);
                if(!(TransportBlockEntity.present(l,port) instanceof WarehouseGate gate))continue;
                var s=gate.getBlockState();var side=s.getValue(WarehouseBlock.Port.FACING);var output=s.getValue(WarehouseBlock.Port.OUTLET);
                if(mouth(l,gate,side,output)==null)continue;
                if(output)eject(l,gate,side);else pull(l,gate,side);
                if(ready(l,r,gate,output)!=null)dispatch.add(new Visit(gate,side,output,index));
            }
            // Buy work only when a physical parcel and a physical destination exist.
            // A partial charge belongs to the core, never to an inventory.
            int target=Math.min(dispatch.size(),r.workers)*WORK;
            if(target>core.joules()){
                int supply=PowerCableBlock.transfer(l,p,null,target-core.joules(),target,true);
                if(core.isRemoved())return;
                core.store(core.joules()+supply);
            }
            int moved=0;
            for(var job:dispatch){
                if(core.joules()<WORK||moved>=r.workers||core.isRemoved())break;
                if(VoxelPlant.read(l,p)!=shape||SignalLanes.held(l,p))break;
                var gate=job.gate();
                if(mouth(l,gate,job.side(),job.output())==null)continue;
                var slot=ready(l,r,gate,job.output());
                if(slot==null)continue;
                core.store(core.joules()-WORK);
                if(job.output()){
                    var source=slot.contents();
                    gate.park(source.copyWithCount(1));
                    slot.change(source.copyWithCount(source.getCount()-1));
                    eject(l,gate,job.side());
                }else{
                    var one=gate.offer();
                    gate.park(ItemStack.EMPTY);
                    slot.change(one.copyWithCount(slot.contents().getCount()+1));
                }
                ++moved;
                r.cursor=job.index()+1;
            }
            live=moved>0;
        }
        var state=l.getBlockState(p);
        if(state.is(block)){
            if(state.getValue(WarehouseBlock.Controller.ACTIVE)!=live)
                l.setBlock(p,state.setValue(WarehouseBlock.Controller.ACTIVE,live),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
            l.scheduleTick(p,block,live||!dispatch.isEmpty()?PERIOD:PERIOD*2);
        }
    }

    private record RailMove(WarehouseGate gate,Direction side,boolean output,int index,Slot slot,
                            BlockPos shelf,WarehouseRails.Route route,@Nullable ShuttleDockEntity terminal,Item article){}
    private static @Nullable WarehouseStock shelf(ServerLevel level,Run r,BlockPos at){
        return r.bays.contains(at)&&TransportBlockEntity.available(level,at)
                &&TransportBlockEntity.present(level,at) instanceof WarehouseStock node?node:null;
    }

    private static void runRails(ServerLevel l,BlockPos p,WarehouseBlock.Controller block,EnergyBuffer core,Run r,long now){
        var reserved=new HashSet<WarehouseRails.Aisle>();
        boolean live=false,recheck=false;
        // A signal blocks new jobs; already-paid parcels are settled normally.
        for(var gatePos:r.gates){
            if(!(TransportBlockEntity.present(l,gatePos) instanceof WarehouseGate gate))continue;
            var trip=gate.journey();
            if(trip==null)continue;
            var side=gate.getBlockState().getValue(WarehouseBlock.Port.FACING);
            var rack=shelf(l,r,trip.shelf());
            if(rack==null||mouth(l,gate,side,trip.output())==null){gate.hide();continue;}
            var lane=r.confirmed(gatePos,trip.path());
            if(lane==null||!gate.advertised()||reserved.contains(lane)){
                var reopened=r.rails.route(gatePos,trip.shelf(),reserved);
                if(reopened==null){gate.hide();continue;}
                // Resume the physical movement of the one paid parcel, without buying it twice.
                gate.launch(trip.shelf(),reopened,trip.output(),now);
                reserved.add(reopened.aisle());live=true;
                continue;
            }
            reserved.add(lane);
            if(now<trip.arrival()){live=true;continue;}
            if(trip.output()){
                gate.land();
                eject(l,gate,side);
                reserved.remove(lane);
            }else{
                var one=gate.offer();
                var slot=fit(rack,one,true);
                if(slot!=null){
                    slot.change(one.copyWithCount(slot.contents().getCount()+1));
                    gate.park(ItemStack.EMPTY);
                    reserved.remove(lane);
                }else recheck=true;
            }
        }

        if(!SignalLanes.held(l,p)){
            int n=r.gates.size(), start=r.cursor;
            var planned=new ArrayList<RailMove>();
            var inbound=inbound(l,r);
            for(int i=0;i<n&&planned.size()<MAX_SHUTTLES;i++){
                int index=Math.floorMod(start+i,n);
                var gatePos=r.gates.get(index);
                if(!(TransportBlockEntity.present(l,gatePos) instanceof WarehouseGate gate)||gate.journey()!=null)continue;
                var s=gate.getBlockState();var side=s.getValue(WarehouseBlock.Port.FACING);var out=s.getValue(WarehouseBlock.Port.OUTLET);
                if(mouth(l,gate,side,out)==null)continue;
                var terminal=out?WarehouseRailBridge.attached(l,gatePos,side):null;
                var article=terminal==null?gate.sample():WarehouseRailBridge.outboundOrder(terminal,gate);
                // Unset or conflicting station orders never buy internal
                // work. An already-paid item still has its original owner.
                if(article==null)continue;
                if(out)eject(l,gate,side);else pull(l,gate,side);
                Predicate<BlockPos> reachable=b->r.rails.reachable(gatePos,b,reserved);
                Predicate<BlockPos> leavesRoom=b->{
                    if(!reachable.test(b))return false;
                    var coming=inbound.get(b);
                    if(coming==null)return true;
                    var rack=shelf(l,r,b);
                    return rack!=null&&roomAfterTransit(rack,coming,gate.offer());
                };
                var slot=out?(gate.empty()?r.stock(l,article,reachable,terminal!=null):null)
                        :(!gate.empty()&&gate.allows(gate.offer())?r.room(l,gate.offer(),leavesRoom):null);
                if(slot==null||!(slot.bin() instanceof WarehouseStock rack))continue;
                var route=r.rails.route(gatePos,rack.getBlockPos(),reserved);
                if(route==null)continue;
                reserved.add(route.aisle());
                planned.add(new RailMove(gate,side,out,index,slot,rack.getBlockPos(),route,terminal,article));
                if(!out)inbound.computeIfAbsent(rack.getBlockPos(),unused->new ArrayList<>()).add(gate.offer());
            }
            // The actual power network meters the core as one device. Bid once
            // for the scheduled simultaneous jobs; do not draw at full rating per cart.
            int target=planned.size()*WORK;
            if(target>core.joules()){
                int supply=PowerCableBlock.transfer(l,p,null,target-core.joules(),target,true);
                if(core.isRemoved())return;
                core.store(core.joules()+supply);
            }
            recheck|=!planned.isEmpty();
            for(var move:planned){
                if(core.joules()<WORK||VoxelPlant.read(l,p)!=r.shape||SignalLanes.held(l,p)||core.isRemoved())break;
                var gate=move.gate();var out=move.output();var slot=move.slot();
                if(gate.journey()!=null||mouth(l,gate,move.side(),out)==null||shelf(l,r,move.shelf())!=slot.bin())continue;
                var current=slot.contents();
                if(out&&(current.isEmpty()||!gate.empty()||!gate.allows(current)))continue;
                if(out){
                    var stop=WarehouseRailBridge.attached(l,gate.getBlockPos(),move.side());
                    if(stop!=move.terminal()||stop!=null&&(WarehouseRailBridge.outboundOrder(stop,gate)!=move.article()
                            ||!WarehouseRailBridge.plain(current,move.article())))continue;
                }
                if(!out&&(gate.empty()||!gate.allows(gate.offer())||fit(slot.bin(),gate.offer(),true)==null))continue;
                core.store(core.joules()-WORK);
                if(out)gate.park(current.copyWithCount(1));
                gate.launch(move.shelf(),move.route(),out,now);
                if(out)slot.change(current.copyWithCount(current.getCount()-1));
                r.cursor=move.index()+1;live=true;
            }
        }
        var state=l.getBlockState(p);
        if(state.is(block)){
            if(state.getValue(WarehouseBlock.Controller.ACTIVE)!=live)
                l.setBlock(p,state.setValue(WarehouseBlock.Controller.ACTIVE,live),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
            l.scheduleTick(p,block,live||recheck?PERIOD:PERIOD*2);
        }
    }

    private static boolean owns(VoxelPlant.Snapshot s){return WarehouseBlock.FAMILY.equals(s.family());}

    record StockReading(int amount,boolean available,boolean formed){}
    static StockReading measure(ServerLevel l,BlockPos p,Direction out,Item item){
        var structure=VoxelPlant.read(l,p);
        var face=structure.parts().get(p);
        if(structure.phase()==VoxelPlant.Phase.OFFLINE)return new StockReading(0,false,false);
        if(!structure.formed()||!owns(structure)||face==null||!face.exposed(out)||structure.core()==null)
            return new StockReading(0,true,false);
        if(!TransportBlockEntity.available(l,structure.core())
                ||!(TransportBlockEntity.present(l,structure.core()) instanceof EnergyBuffer core))
            return new StockReading(0,false,true);
        var r=cached(l,core,structure);
        // An unloaded rack is unknown, not a zero that restarts a supply line.
        return new StockReading(r.balances.getOrDefault(item,0),r.summary.size()==r.bays.size(),true);
    }

    /// Project live and paused paid parcels without converting them into stock.
    private static Map<BlockPos,List<ItemStack>> inbound(ServerLevel l,Run r){
        var slots=new HashMap<BlockPos,List<ItemStack>>();
        for(var address:r.gates){
            if(!(TransportBlockEntity.present(l,address) instanceof WarehouseGate gate)||gate.empty())continue;
            var trip=gate.journey();
            if(trip!=null&&!trip.output()&&r.bays.contains(trip.shelf()))
                slots.computeIfAbsent(trip.shelf(),unused->new ArrayList<>()).add(gate.offer());
        }
        return slots;
    }

    private static @Nullable Run railTerminal(ServerLevel l,WarehouseGate gate){
        var shape=VoxelPlant.read(l,gate.getBlockPos());
        if(!shape.formed()||!owns(shape)||shape.core()==null||!TransportBlockEntity.available(l,shape.core())
                ||!(TransportBlockEntity.present(l,shape.core()) instanceof EnergyBuffer core))return null;
        var run=cached(l,core,shape);
        return run.rails.installed&&run.gates.contains(gate.getBlockPos())?run:null;
    }

    static boolean trainRoute(ServerLevel l,WarehouseGate gate){
        var run=railTerminal(l,gate);
        if(run==null)return false;
        for(var bay:run.bays)if(run.rails.reachable(gate.getBlockPos(),bay,Set.of()))return true;
        return false;
    }

    /// A wagon may not leave a parcel in the throat of an already-full
    /// station. Count actual addresses only, including earlier paid carts.
    static boolean roomForTrain(ServerLevel level,WarehouseGate gate,ItemStack one){
        var run=railTerminal(level,gate);
        if(run==null)return false;
        var held=inbound(level,run);
        // Another arm may already have put an item in its physical throat
        // this tick. Count those earlier arrivals before the next external
        // stroke, even though the internal trolley has not bought travel yet.
        for(var address:run.gates){
            if(address.equals(gate.getBlockPos())
                    || !(TransportBlockEntity.present(level,address) instanceof WarehouseGate other)
                    || other.empty()||other.journey()!=null
                    || other.getBlockState().getValue(WarehouseBlock.Port.OUTLET)
                    || !other.allows(other.offer()))continue;
            var offer=other.offer();
            var room=firstTrainRoom(level,run,address,offer,held);
            if(room instanceof WarehouseStock rack)
                held.computeIfAbsent(rack.getBlockPos(),unused->new ArrayList<>()).add(offer);
        }
        return firstTrainRoom(level,run,gate.getBlockPos(),one,held)!=null;
    }

    private static @Nullable Container firstTrainRoom(ServerLevel level,Run run,BlockPos address,ItemStack one,
                                                      Map<BlockPos,List<ItemStack>> held){
        var result=run.room(level,one,p->{
            if(!run.rails.reachable(address,p,Set.of()))return false;
            var claims=held.get(p);
            if(claims==null)return true;
            var stock=shelf(level,run,p);
            return stock!=null&&roomAfterTransit(stock,claims,one);
        });
        return result==null?null:result.bin();
    }

    /// Diagnostics follow the same route planner as dispatch. An occupied lane
    /// does not count as a structural break, and compact warehouses need no rail.
    static boolean strandedGate(ServerLevel level,BlockPos gate){
        var shape=VoxelPlant.read(level,gate);
        if(!shape.formed()||!owns(shape)||shape.core()==null
                ||!(TransportBlockEntity.present(level,shape.core()) instanceof EnergyBuffer core))return false;
        var run=cached(level,core,shape);
        if(!run.rails.installed||!run.gates.contains(gate))return false;
        for(var rack:run.bays)if(run.rails.reachable(gate,rack,Set.of()))return false;
        return true;
    }

    static Component status(ServerLevel l,BlockPos p){
        var shape=VoxelPlant.read(l,p);
        if(!shape.formed()||!owns(shape)||shape.core()==null
                ||!(TransportBlockEntity.present(l,shape.core()) instanceof EnergyBuffer core))return shape.message();
        var r=cached(l,core,shape);
        return r.rails.installed?Component.translatable(WarehouseBlock.STATUS+"aisles",r.occupied,r.bays.size()*WarehouseStock.SLOTS,r.rails.count)
                :Component.translatable(WarehouseBlock.STATUS+"stock",r.occupied,r.bays.size()*WarehouseStock.SLOTS,r.workers);
    }
}
