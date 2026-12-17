package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;
import org.jspecify.annotations.Nullable;

/// The gate owns water that actually entered. Its bill is independent of terrain
/// capacity, so surveying a deep excavation never creates water.
public final class ReservoirEntity extends BlockEntity {
    private static final int[] EMPTY=new int[0];
    private int water, delivered, clientLevel=-1;private long overflow, intake, nextSurvey;
    private int[] clientRows=EMPTY,packedShelf=EMPTY;private EarthenBasin.@Nullable Shelf modelShelf;private EarthenBasin.@Nullable Chart chart;
    private List<VoxelPlant.Part> rawIntakes=List.of();private long lastRiverStep=Long.MIN_VALUE;
    private VoxelPlant.@Nullable Snapshot previous;private boolean dirty=true;
    private final Journal journal=new Journal();
    public ReservoirEntity(BlockPos p,BlockState s){super(ContentRegistry.RESERVOIR_BODY.get(),p,s);}
    public void dirty(){dirty=true;}
    public int volume(){return water;}public int sent(){return delivered;}public long overflow(){return overflow;}
    public int shownHeight(){return clientLevel;}public int[] shownRows(){return clientRows;}
    public EarthenBasin.Chart chart(ServerLevel l,VoxelPlant.Snapshot shape){
        if(chart==null||dirty||previous!=shape||l.getGameTime()>=nextSurvey){
            if(previous!=shape)rawIntakes=shape.parts().values().stream().filter(p->p.state().getBlock() instanceof DamPlant.Intake&&!p.state().getValue(DamPlant.Intake.DRAW)&&p.exposed(p.state().getValue(DamPlant.Intake.FACING))).toList();
            previous=shape;dirty=false;nextSurvey=l.getGameTime()+400+Math.floorMod(worldPosition.hashCode(),80);
            chart=EarthenBasin.survey(l,worldPosition,shape);
            ReservoirWatch.track(l,worldPosition);
        }
        return chart;
    }
    private int[] encoded(EarthenBasin.Shelf h){
        if(h==null||water==0)return EMPTY;
        // The contour transmits row spans, not every wet cubic metre. Same-layer
        // flow only changes the height; an unchanged short row list is cheap.
        int[] cols=h.surface(),packed=new int[cols.length];int n=0;
        for(int i=0;i<cols.length;i++){int first=cols[i],end=first;
            while(i+1<cols.length&&cols[i+1]==end+1&&(cols[i+1]>>>8)==(first>>>8))end=cols[++i];
            packed[n++]=(first<<8)|(end&255);
        }
        return Arrays.copyOf(packed,n);
    }
    private void publish(ServerLevel l,EarthenBasin.Chart basin){
        if(!basin.certain())return;int height=water==0?-1:(int)Math.round((basin.surfaceY(water)-worldPosition.getY()+32)*32);
        var h=water==0?null:basin.at(water);if(h!=modelShelf){packedShelf=encoded(h);modelShelf=h;}int[] rows=packedShelf;
        if(height==clientLevel&&Arrays.equals(rows,clientRows))return;
        clientLevel=height;clientRows=rows;var state=getBlockState();l.sendBlockUpdated(worldPosition,state,state,Block.UPDATE_CLIENTS);
    }
    /// The runner may debit only water above its wet-side sill. Its separate
    /// shaft or alternator is credited after the same fluid transaction commits.
    int pass(FluidLine line,int limit){
        if(limit<=0||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return 0;
        try(var tx=Transaction.openRoot()){int n=line.supply(Math.min(limit,water),tx);if(n<=0)return 0;
            journal.move(-n,tx);tx.commit();return n;}
    }
    public Component report(ServerLevel l,VoxelPlant.Snapshot shell){
        var c=chart(l,shell);return Component.translatable(DamPlant.K+"meter",water,c.capacity(),c.shelves().size(),delivered,overflow,Component.translatable(DamPlant.K+c.edge().name().toLowerCase(Locale.ROOT)));
    }
    public void step(ServerLevel l,BlockState s){
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return;
        var shell=VoxelPlant.read(l,worldPosition);if(!shell.formed())return;
        var c=chart(l,shell);if(!c.certain())return;
        if(water>c.capacity()){int spill=water-c.capacity();water-=spill;overflow+=spill;setChanged();}
        // A real river mouth may pass water only down to its own waterline.
        // Cooldown belongs to the gate, not to getCapability or a neighbor wake.
        if(lastRiverStep==Long.MIN_VALUE||l.getGameTime()-lastRiverStep>=10){
            lastRiverStep=l.getGameTime();
            for(var port:rawIntakes){
                int room=c.floorAt(l.getSeaLevel())-water;if(room<=0)break;
                if(l.hasNeighborSignal(port.pos()))continue;
                var wet=port.pos().relative(port.state().getValue(DamPlant.Intake.FACING));
                RiverReach.draw(l,wet,Math.min(room,125),false,n->{try(var tx=Transaction.openRoot()){journal.move(n,tx);tx.commit();return n;}});
            }
        }
        int opening=s.getValue(DamPlant.Gate.OPENING);
        if(opening>0&&water>c.floorAt(worldPosition.getY())&&!l.hasNeighborSignal(worldPosition)){
            var d=s.getValue(DamPlant.Gate.FACING);var target=worldPosition.relative(d);var state=PowerCableBlock.loaded(l,target);
            if(shell.parts().get(worldPosition).exposed(d)&&state!=null&&!(state.getBlock() instanceof HeadRunnerBlock)){
                var line=FluidLine.fromPump(l,target,d.getOpposite());int budget=Math.min(opening*96,water-c.floorAt(worldPosition.getY()));
                int head=(int)Math.floor(c.surfaceY(water)*16);
                if(budget>0&&head>=Math.max(16*worldPosition.getY(),line.receivingHead16(target,worldPosition,budget,false))){
                    try(var tx=Transaction.openRoot()){
                        int n=line.supply(budget,tx);
                        if(n==0&&!(state.getBlock() instanceof FluidPipeBlock)){
                            var sink=l.getCapability(Capabilities.Fluid.BLOCK,target,d.getOpposite());
                            if(sink!=null)for(int i=0;i<sink.size()&&n==0;i++)n=sink.insert(i,FluidResource.of(Fluids.WATER),budget,tx);
                        }
                        if(n>0){journal.move(-n,tx);tx.commit();}
                        else if(state.isAir()){water-=budget;overflow+=budget;setChanged();}
                    }
                }
            }
        }
        publish(l,c);
    }
    static @Nullable Fill intake(ServerLevel l,BlockPos p,@Nullable Direction side){
        var state=PowerCableBlock.loaded(l,p);if(state==null||!(state.getBlock() instanceof DamPlant.Intake)||l.hasNeighborSignal(p))return null;
        var f=state.getValue(DamPlant.Intake.FACING);if(side!=null&&side!=f)return null;
        var s=VoxelPlant.read(l,p);var m=s.parts().get(p);if(!s.formed()||m==null||!m.exposed(f)||s.core()==null||!(l.getBlockEntity(s.core()) instanceof ReservoirEntity e))return null;
        var c=e.chart(l,s);return !c.certain()?null:new Fill(l,p.immutable(),f,e,state.getValue(DamPlant.Intake.DRAW));
    }
    record Fill(ServerLevel level,BlockPos pos,Direction face,ReservoirEntity body,boolean out) implements ResourceHandler<FluidResource>{
        public int room(){return body.chart==null?0:Math.max(0,body.chart.capacity()-body.water);}
        public int available(){return !out||body.chart==null?0:Math.max(0,Math.min(body.chart.capacity(),body.water)-body.chart.floorAt(pos.getY()));}
        boolean same(){var live=intake(level,pos,face);return live!=null&&live.out==out&&live.body==body;}
        public int size(){return 1;}
        public FluidResource getResource(int i){return i==0&&same()&&body.water>0?FluidResource.of(Fluids.WATER):FluidResource.EMPTY;}
        public long getAmountAsLong(int i){return i==0&&same()?body.water:0;}
        public long getCapacityAsLong(int i,FluidResource f){return isValid(i,f)&&body.chart!=null?Math.max(body.water,body.chart.capacity()):0;}
        public boolean isValid(int i,FluidResource f){return i==0&&(f.isEmpty()||f.equals(FluidResource.of(Fluids.WATER)))&&same();}
        public int insert(int i,FluidResource f,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(f,n);
            if(out||!isValid(i,f))return 0;int k=Math.min(n,room());if(k>0)body.journal.move(k,tx);return k;}
        public int extract(int i,FluidResource f,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(f,n);
            if(!out||!isValid(i,f))return 0;int k=Math.min(n,available());if(k>0)body.journal.move(-k,tx);return k;}
    }
    private final class Journal extends SnapshotJournal<Integer>{
        protected Integer createSnapshot(){return water;}protected void revertToSnapshot(Integer old){water=old;}
        protected void onRootCommit(Integer old){if(water!=old){if(water>old)intake+=water-old;else delivered=(int)Math.min(Integer.MAX_VALUE,(long)delivered+old-water);setChanged();if(level instanceof ServerLevel l)DamPlant.Gate.wake(l,worldPosition,2);}}
        void move(int n,TransactionContext tx){updateSnapshots(tx);water+=n;}
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider regs){var t=new CompoundTag();t.putInt("lake_level",clientLevel);t.putIntArray("lake_rows",clientRows);return t;}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("reservoir",water);o.putInt("deliveries",delivered);o.putLong("inflow",intake);o.putLong("overflow",overflow);}
    @Override protected void loadAdditional(ValueInput i){
        if(i.getInt("lake_level").isPresent()){clientLevel=i.getIntOr("lake_level",-1);clientRows=i.getIntArray("lake_rows").orElse(EMPTY);return;}
        super.loadAdditional(i);water=Math.max(0,i.getIntOr("reservoir",0));delivered=Math.max(0,i.getIntOr("deliveries",0));intake=Math.max(0,i.getLongOr("inflow",0));overflow=Math.max(0,i.getLongOr("overflow",0));dirty=true;
    }
    @Override public void setRemoved(){if(level instanceof ServerLevel l)ReservoirWatch.forget(l,worldPosition);super.setRemoved();}
}
