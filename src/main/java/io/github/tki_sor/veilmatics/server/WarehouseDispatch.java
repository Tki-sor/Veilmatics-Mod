package io.github.tki_sor.veilmatics.server;

import java.util.*;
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
    private record Summary(Set<Item> items,boolean vacancy,int occupied){}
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
        final int workers;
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
            for(var p:bays)if(TransportBlockEntity.present(l,p) instanceof WarehouseStock rack)index(rack);
        }
        void index(WarehouseStock rack){
            var p=rack.getBlockPos();
            if(!bays.contains(p))return;
            var categories=new HashSet<Item>();
            int used=0;
            for(int i=0;i<rack.getContainerSize();i++){
                var stack=rack.getItem(i);
                if(!stack.isEmpty()){categories.add(stack.getItem());used++;}
            }
            var next=new Summary(categories,used<rack.getContainerSize(),used);
            var old=summary.put(p,next);
            if(next.equals(old))return;
            occupied+=used-(old==null?0:old.occupied());
            if(next.vacancy())open.add(p);else open.remove(p);
            if(used>0)nonempty.add(p);else nonempty.remove(p);
            if(old!=null) for(var item:old.items())if(!categories.contains(item)){
                var group=classes.get(item);
                if(group!=null&&group.remove(p)&&group.isEmpty())classes.remove(item);
            }
            for(var item:categories)classes.computeIfAbsent(item,i->new LinkedHashSet<>()).add(p);
        }
        @Nullable Slot stock(ServerLevel l,Item item){
            var candidates=item==Items.AIR?nonempty:classes.get(item);
            if(candidates==null)return null;
            for(var p:candidates)if(TransportBlockEntity.present(l,p) instanceof WarehouseStock rack&&TransportBlockEntity.available(l,p)){
                var read=take(rack,item);if(read!=null)return read;
            }
            return null;
        }
        @Nullable Slot room(ServerLevel l,ItemStack one){
            var group=classes.get(one.getItem());
            if(group!=null)for(var p:group) if(TransportBlockEntity.present(l,p) instanceof WarehouseStock rack&&TransportBlockEntity.available(l,p)){
                var write=fit(rack,one,false);if(write!=null)return write;
            }
            for(var p:open)if(TransportBlockEntity.present(l,p) instanceof WarehouseStock rack&&TransportBlockEntity.available(l,p)){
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

    private static @Nullable Slot take(Container store,Item kind){
        for(int i=0;i<store.getContainerSize();i++){
            var item=store.getItem(i);
            if(!item.isEmpty()&&(kind==Items.AIR||item.is(kind)))return new Slot(store,i);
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
        if(port.empty()||!port.allows(port.offer()))return false;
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

    private static boolean owns(VoxelPlant.Snapshot s){return WarehouseBlock.FAMILY.equals(s.family());}

    static Component status(ServerLevel l,BlockPos p){
        var shape=VoxelPlant.read(l,p);
        if(!shape.formed()||!owns(shape)||shape.core()==null
                ||!(TransportBlockEntity.present(l,shape.core()) instanceof EnergyBuffer core))return shape.message();
        var r=cached(l,core,shape);
        return Component.translatable(WarehouseBlock.STATUS+"stock",r.occupied,r.bays.size()*WarehouseStock.SLOTS,r.workers);
    }
}
