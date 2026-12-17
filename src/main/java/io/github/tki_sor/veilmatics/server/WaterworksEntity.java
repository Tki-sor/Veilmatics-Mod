package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.VesselCourses;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// Authoritative finite water and paid shaft work; dismantling a bay does not duplicate
/// or erase a bucket. Overfull plants refuse new water until drained or extended.
public final class WaterworksEntity extends BlockEntity {
    private static final FluidResource WATER=FluidResource.of(Fluids.WATER);
    private int water,paid,cursor;
    private boolean glassDirty=true;
    private long due;
    private VoxelPlant.@Nullable Snapshot last;
    WaterworksRack rack=WaterworksRack.EMPTY;
    private final Liquid liquid=new Liquid();
    public WaterworksEntity(BlockPos p,BlockState s){super(ContentRegistry.WATERWORKS_STORE.get(),p,s);}
    public int volume(){return water;}
    public int prepayment(){return paid;}
    void refresh(VoxelPlant.Snapshot shape){
        if(shape==last)return;
        last=shape;rack=WaterworksRack.form(shape);glassDirty=true;due=0;
    }
    static @Nullable WaterworksEntity at(ServerLevel l,VoxelPlant.Snapshot shape){
        var core=shape.core();
        return core!=null && TransportBlockEntity.present(l,core) instanceof WaterworksEntity unit && !unit.isRemoved()?unit:null;
    }
    static @Nullable Tap tap(ServerLevel l,BlockPos pos,@Nullable Direction face){
        var s=PowerCableBlock.loaded(l,pos);
        if(s==null || !(s.getBlock() instanceof WaterworksBlock.Port) || l.hasNeighborSignal(pos))return null;
        var neck=s.getValue(WaterworksBlock.Port.FACING);
        if(face!=null && face!=neck)return null;
        var shape=VoxelPlant.read(l,pos);
        if(!shape.formed())return null;
        var part=shape.parts().get(pos);
        if(part==null || !part.exposed(neck))return null;
        var store=at(l,shape);
        if(store==null)return null;
        store.refresh(shape);
        return store.rack.courses().capacity()>0 ? new Tap(l,pos.immutable(),neck,store,s.getValue(WaterworksBlock.Port.OUTLET)):null;
    }

    /// Another mod can cache the same NeoForge wall handle across a closed gate,
    /// a rebuild, or a reversed manifold. It never owns stock or pins a controller.
    record WallHandle(ServerLevel level,BlockPos pos,@Nullable Direction side) implements ResourceHandler<FluidResource>{
        private @Nullable Tap live(int slot){return slot==0?tap(level,pos,side):null;}
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){var t=live(slot);return t==null?FluidResource.EMPTY:t.getResource(slot);}
        @Override public long getAmountAsLong(int slot){var t=live(slot);return t==null?0:t.getAmountAsLong(slot);}
        @Override public long getCapacityAsLong(int slot,FluidResource f){var t=live(slot);return t==null?0:t.getCapacityAsLong(slot,f);}
        @Override public boolean isValid(int slot,FluidResource f){var t=live(slot);return t!=null&&t.isValid(slot,f);}
        @Override public int insert(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            var t=live(slot);return t==null?0:t.insert(slot,f,n,tx);
        }
        @Override public int extract(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            var t=live(slot);return t==null?0:t.extract(slot,f,n,tx);
        }
    }

    private final class Liquid extends SnapshotJournal<Integer> {
        @Override protected Integer createSnapshot(){return water;}
        @Override protected void revertToSnapshot(Integer n){water=n;}
        @Override protected void onRootCommit(Integer old){
            if(old!=water){setChanged();glassDirty=true;}
        }
        int move(int n,boolean fill,TransactionContext tx){
            int take=fill?Math.min(n,Math.max(0,rack.courses().capacity()-water)):Math.min(n,water);
            if(take>0){updateSnapshots(tx);water+=fill?take:-take;}
            return take;
        }
    }

    record Tap(ServerLevel level,BlockPos pos,Direction face,WaterworksEntity owner,boolean out)
            implements ResourceHandler<FluidResource>{
        private boolean same(){
            var live=tap(level,pos,face);
            return live!=null && live.owner==owner && live.out==out;
        }
        int available(){return out ? Math.max(0,owner.water-owner.rack.courses().below16(pos.getY()*16+8)):0;}
        int room(){return !out?Math.max(0,owner.rack.courses().capacity()-owner.water):0;}
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){return slot==0 && same() && owner.water>0?WATER:FluidResource.EMPTY;}
        @Override public long getAmountAsLong(int slot){return slot==0 && same()?owner.water:0;}
        @Override public long getCapacityAsLong(int slot,FluidResource fluid){return isValid(slot,fluid)?Math.max(owner.water,owner.rack.courses().capacity()):0;}
        @Override public boolean isValid(int slot,FluidResource fluid){return slot==0 && (fluid.isEmpty()||fluid.equals(WATER)) && same();}
        @Override public int insert(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            return !out && isValid(slot,f)?owner.liquid.move(n,true,tx):0;
        }
        @Override public int extract(int slot,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);
            return out && isValid(slot,f)?owner.liquid.move(Math.min(n,available()),false,tx):0;
        }
    }

    void step(ServerLevel l){
        long now=l.getGameTime();
        if(now<due || (!glassDirty && water==0))return;
        due=now+PowerWindow.TICKS;
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return;
        var shape=VoxelPlant.read(l,worldPosition);
        refresh(shape);
        due=now+PowerWindow.TICKS;
        if(!shape.formed() || rack==WaterworksRack.EMPTY || !worldPosition.equals(shape.core()))return;
        if(glassDirty){
            glassDirty=false;
            FloatSwitch.wake(l,worldPosition);
            for(var p:rack.windows()){
                FloatSwitch.wake(l,p);
                var s=PowerCableBlock.loaded(l,p);
                if(s!=null && s.getBlock() instanceof WaterworksBlock.Glass) {
                    int band=Math.ceilDiv(rack.courses().wet16(p.getY(),water),4);
                    if(band!=s.getValue(WaterworksBlock.Glass.LEVEL))
                        l.setBlock(p,s.setValue(WaterworksBlock.Glass.LEVEL,band),Block.UPDATE_CLIENTS);
                }
            }
        }
        if(water<=0 || rack.ports().isEmpty() || l.hasNeighborSignal(worldPosition))return;
        for(int i=0;i<rack.ports().size();i++){
            int index=Math.floorMod(cursor+i,rack.ports().size());
            var p=rack.ports().get(index);var tap=tap(l,p,null);
            if(tap==null || !tap.out || tap.owner!=this)continue;
            Direction face=tap.face;
            var line=FluidLine.makeup(l,p.relative(face),face.getOpposite());
            if(line.exhausted()||line.hot()||line.room()<=0||line.feeds(worldPosition))continue;
            var courses=rack.courses();int crest=Math.max(p.getY()*16+8,line.crest16(p));
            int free=Math.min(line.room(),courses.gravity(water,p.getY()*16+8,crest));
            // Surge above installed capacity remains accessible from the lowest wall port.
            if(water>courses.capacity() && crest<=courses.surface16(water))
                free=Math.max(free,Math.min(water-courses.capacity(),VesselCourses.PACKET_MB));
            int need=Math.min(water,Math.min(line.room(),VesselCourses.PACKET_MB*Math.min(8,rack.motors().size())));
            int cost=courses.liftJPerMb(water,crest);
            // Above eight blocks the line needs a real intermediate lift station.
            if(crest-courses.surface16(water)>8*16)need=0;
            int assisted=0;
            if(free==0 && need>0){
                int max=Math.min(need*cost,32_000);
                for(var motor:rack.motors()){
                    if(paid>=max)break;
                    var ms=PowerCableBlock.loaded(l,motor);
                    if(ms==null || !(ms.getBlock() instanceof WaterworksBlock.Impeller) || l.hasNeighborSignal(motor))continue;
                    int packet=Math.min(VesselCourses.PACKET_MB*cost,2000);
                    int received=PowerCableBlock.transfer(l,motor,null,Math.min(max-paid,packet),packet,true);
                    if(received>0){
                        paid+=received;setChanged();
                        l.setBlock(motor,ms.cycle(WaterworksBlock.Impeller.STROKE),Block.UPDATE_CLIENTS);
                    }
                }
                assisted=Math.min(need,paid/cost);
            }
            int want=free>0?Math.min(free,line.room()):assisted;
            if(want==0)continue;
            int moved;
            try(var tx=Transaction.openRoot()){
                if(!tap.same())continue;
                moved=line.supply(want,tx);
                if(moved<=0 || liquid.move(moved,false,tx)!=moved)continue;
                tx.commit();
            }
            if(free==0)paid-=moved*cost;
            cursor=(index+1)%rack.ports().size(); setChanged();break;
        }
    }
    @Override protected void loadAdditional(ValueInput input){
        super.loadAdditional(input);water=Math.max(0,input.getIntOr("water_mb",0));paid=Math.clamp(input.getIntOr("pump_j",0),0,32_000);
        cursor=Math.max(0,input.getIntOr("next_port",0));last=null;rack=WaterworksRack.EMPTY;glassDirty=true;due=0;
    }
    @Override protected void saveAdditional(ValueOutput output){
        super.saveAdditional(output);output.putInt("water_mb",water);output.putInt("pump_j",paid);output.putInt("next_port",cursor);
    }
}
