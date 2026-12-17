package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.CoastalStillBlock.*;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;
import org.jspecify.annotations.Nullable;

/// Using an existing boiler stroke here excludes that same stroke from turbines.
/// Salt-bearing water never crosses the public fresh-water capability.
public final class DistillationBody extends BlockEntity {
    private static final Direction[] FACES=Direction.values();
    private static final int FEED=250,FRESH=200,REJECT=50,MAX=VoxelPlant.PART_LIMIT*2000+4000;
    public static int heatCost(int effects){return switch(effects){case 1->4000;case 2->3000;case 3->2500;default->2000;};}
    private VoxelPlant.@Nullable Snapshot cached;
    private DistillationStages.@Nullable Bank bank;
    private final Journal journal=new Journal();
    private int raw,product,waste,heat,nextTrain,faceCursor,lastCost,lastDraw;
    private long meteredSea,meteredFresh,meteredBrine,meteredHeat;
    public long intakeMeter(){return meteredSea;}public long freshMeter(){return meteredFresh;}public long returnMeter(){return meteredBrine;}public long heatMeter(){return meteredHeat;}
    private String reason="waiting";
    public DistillationBody(BlockPos p,BlockState s){super(ContentRegistry.DISTILLATION_BODY.get(),p,s);}
    static @Nullable DistillationBody find(ServerLevel l,VoxelPlant.Snapshot s){
        return s.core()!=null&&TransportBlockEntity.present(l,s.core()) instanceof DistillationBody body&&!body.isRemoved()?body:null;
    }
    void refresh(VoxelPlant.Snapshot s){if(cached!=s){bank=DistillationStages.survey(s);cached=s;}}
    public int raw(){return raw;}public int fresh(){return product;}public int brine(){return waste;}public int heat(){return heat;}
    int storage(){return 2000+1000*(bank==null?0:bank.units());}
    public Component read(){return Component.translatable(K+"reading",bank==null?0:bank.trains().size(),bank==null?0:bank.depths(),
                raw,product,waste,lastDraw,lastCost,Component.translatable(K+reason));}

    static boolean marine(ServerLevel l,BlockPos p){
        if(l.dimension()!=Level.OVERWORLD||p.getY()>l.getSeaLevel()-1||p.getY()<l.getSeaLevel()-8||!PowerCableBlock.activePosition(l,p))return false;
        var s=PowerCableBlock.loaded(l,p);
        return s!=null&&s.is(Blocks.WATER)&&s.getFluidState().isSource()&&l.getBiome(p).is(BiomeTags.IS_OCEAN);
    }
    private static @Nullable BlockPos marineFace(ServerLevel l,VoxelPlant.Part p){
        var f=p.state().getValue(Port.FACING);var at=p.pos().relative(f);
        return !l.hasNeighborSignal(p.pos())&&p.exposed(f)&&marine(l,at)?at:null;
    }
    private void dial(ServerLevel l,DistillationStages.Effect e,int charge,boolean active){
        var s=PowerCableBlock.loaded(l,e.evaporator());
        if(s!=null&&s.getBlock() instanceof Vessel&&s.getValue(Vessel.CHARGE)!=charge)
            l.setBlock(e.evaporator(),s.setValue(Vessel.CHARGE,charge),Block.UPDATE_CLIENTS);
        if(s!=null&&s.getBlock() instanceof Vessel v&&!l.getBlockTicks().hasScheduledTick(e.evaporator(),v))l.scheduleTick(e.evaporator(),v,9);
        if(!active)return;
        var c=PowerCableBlock.loaded(l,e.condenser());
        if(c!=null&&c.getBlock() instanceof Bundle b){
            if(!c.getValue(Bundle.ACTIVE))l.setBlock(e.condenser(),c.setValue(Bundle.ACTIVE,true),Block.UPDATE_CLIENTS);
            if(!l.getBlockTicks().hasScheduledTick(e.condenser(),b))l.scheduleTick(e.condenser(),b,8);
        }
    }
    boolean cycle(ServerLevel l,VoxelPlant.Snapshot s){
        refresh(s);lastDraw=0;
        if(bank==null||bank.trains().isEmpty()||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        if(l.hasNeighborSignal(worldPosition)){reason="paused";return false;}
        boolean active=deliver(l,bank);
        var suction=new HashSet<BlockPos>();
        for(var p:bank.intake()){
            var at=marineFace(l,p);
            if(at!=null&&suction.add(at)&&raw<storage()){int fill=Math.min(250,storage()-raw);raw+=fill;meteredSea+=fill;setChanged();active=true;}
        }
        if(waste>0)for(var p:bank.outfall()){
            var at=marineFace(l,p);
            if(at!=null&&!suction.contains(at)){int spill=Math.min(250,waste);waste-=spill;meteredBrine+=spill;setChanged();active=true;if(waste==0)break;}
        }
        if(raw<FEED){reason="inlet";return active;}
        if(product+FRESH>storage()){reason="fresh_full";return active;}
        if(waste+REJECT>storage()){reason="brine_full";return active;}
        var ordered=bank.trains();
        int start=Math.floorMod(nextTrain,ordered.size());
        boolean worked=false;
        for(int i=0;i<ordered.size()&&raw>=FEED&&product+FRESH<=storage()&&waste+REJECT<=storage();i++){
            var train=ordered.get((start+i)%ordered.size());int fee=heatCost(train.size());lastCost=fee;
            if(heat<fee){
                var head=s.parts().get(worldPosition);
                for(int j=0;j<FACES.length;j++){
                    int index=(faceCursor+j)%FACES.length;var f=FACES[index];
                    if(head==null||!head.exposed(f))continue;
                    var supply=SteamMain.select(l,worldPosition,f);
                    // A newly filled boiler may kindle on an EMPTY selection. An
                    // unrelated or shut fixture yields zero and moves no fuel.
                    int received=supply.take(l,true);
                    if(received>0){heat+=received;meteredHeat+=received;lastDraw+=received;faceCursor=(index+1)%6;setChanged();break;}
                }
            }
            if(heat<fee){for(var e:train)dial(l,e,heat>0?2:1,false);continue;}
            heat-=fee;raw-=FEED;product+=FRESH;meteredFresh+=FRESH;waste+=REJECT;worked=true;active=true;
            for(var e:train)dial(l,e,3,true);
            nextTrain=(start+i+1)%ordered.size();setChanged();
        }
        reason=worked?"running":"steam";return active;
    }
    private boolean deliver(ServerLevel l,DistillationStages.Bank network){
        if(product<=0)return false;var water=FluidResource.of(Fluids.WATER);
        for(var p:network.fresh()){
            var face=p.state().getValue(Port.FACING);var next=p.pos().relative(face);
            if(l.hasNeighborSignal(p.pos())||PowerCableBlock.loaded(l,next)==null)continue;
            var owner=tap(l,p.pos(),face);if(owner==null||owner.body()!=this)continue;
            try(var tx=Transaction.openRoot()){
                int limit=Math.min(product,500);
                int accepted=FluidLine.fromPump(l,next,face.getOpposite()).supply(limit,tx);
                if(accepted==0){
                    var other=l.getCapability(Capabilities.Fluid.BLOCK,next,face.getOpposite());
                    if(other!=null)for(int i=0;i<other.size()&&accepted==0;i++)accepted=other.insert(i,water,limit,tx);
                }
                if(accepted>0&&owner.same()&&product>=accepted){journal.debit(accepted,tx);tx.commit();return true;}
            }
        }return false;
    }
    static @Nullable Tap tap(ServerLevel l,BlockPos p,@Nullable Direction side){
        var s=PowerCableBlock.loaded(l,p);
        if(s==null||!(s.getBlock() instanceof Port)||s.getValue(Port.MODE)!=1||l.hasNeighborSignal(p))return null;
        var out=s.getValue(Port.FACING);if(side!=null&&side!=out)return null;
        var snap=VoxelPlant.read(l,p);var member=snap.parts().get(p);var b=find(l,snap);
        if(!snap.formed()||b==null||member==null||!member.exposed(out)||l.hasNeighborSignal(b.worldPosition))return null;
        b.refresh(snap);return new Tap(l,p.immutable(),out,b);
    }
    record Tap(ServerLevel level,BlockPos pos,Direction face,DistillationBody body) implements ResourceHandler<FluidResource>{
        boolean same(){var t=tap(level,pos,face);return t!=null&&t.body==body;}
        @Override public int size(){return 1;}
        @Override public long getCapacityAsLong(int i,FluidResource f){return isValid(i,f)?Math.max(body.storage(),body.product):0;}
        @Override public long getAmountAsLong(int i){return i==0&&same()?body.product:0;}
        @Override public FluidResource getResource(int i){return getAmountAsLong(i)>0?FluidResource.of(Fluids.WATER):FluidResource.EMPTY;}
        @Override public boolean isValid(int i,FluidResource f){return i==0&&(f.isEmpty()||f.equals(FluidResource.of(Fluids.WATER)))&&same();}
        @Override public int insert(int i,FluidResource f,int n,TransactionContext tx){return 0;}
        @Override public int extract(int i,FluidResource f,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,n);if(!isValid(i,f))return 0;
            int count=Math.min(n,body.product);body.journal.debit(count,tx);return count;
        }
    }
    private final class Journal extends SnapshotJournal<Integer>{
        @Override protected Integer createSnapshot(){return product;}
        @Override protected void revertToSnapshot(Integer p){product=p;}
        @Override protected void onRootCommit(Integer was){if(was!=product)setChanged();}
        void debit(int n,TransactionContext tx){if(n>0){updateSnapshots(tx);product-=n;}}
    }
    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);o.putLong("meter_sea",meteredSea);o.putLong("meter_fresh",meteredFresh);o.putLong("meter_brine",meteredBrine);o.putLong("meter_heat",meteredHeat);o.putInt("intake",raw);o.putInt("fresh",product);o.putInt("reject",waste);o.putInt("paid_heat",heat);o.putInt("train",nextTrain);
    }
    @Override protected void loadAdditional(ValueInput i){
        super.loadAdditional(i);meteredSea=Math.max(0,i.getLongOr("meter_sea",0));meteredFresh=Math.max(0,i.getLongOr("meter_fresh",0));meteredBrine=Math.max(0,i.getLongOr("meter_brine",0));meteredHeat=Math.max(0,i.getLongOr("meter_heat",0));raw=Math.clamp(i.getIntOr("intake",0),0,MAX);product=Math.clamp(i.getIntOr("fresh",0),0,MAX);
        waste=Math.clamp(i.getIntOr("reject",0),0,MAX);heat=Math.clamp(i.getIntOr("paid_heat",0),0,Expansion.EXPANDED_J+4000);
        nextTrain=Math.clamp(i.getIntOr("train",0),0,VoxelPlant.PART_LIMIT);cached=null;bank=null;
    }
}
