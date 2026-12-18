package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/// A fitted platen owns one physical bill while pressure builds. There is no
/// side capability: nothing can extract a second copy of an installed wafer.
public final class EtchDryBed extends BlockEntity {
    private record Charge(boolean loaded,Direction entry,boolean track,Direction drive,long arrival){}
    private static final Charge EMPTY=new Charge(false,Direction.NORTH,false,Direction.EAST,-1);
    private Charge charge=EMPTY;
    private int previousJ,paidJ;
    private long meteredAt=-1;
    private final SnapshotJournal<Charge> changes=new SnapshotJournal<>(){
        @Override protected Charge createSnapshot(){return charge;}
        @Override protected void revertToSnapshot(Charge before){charge=before;}
        @Override protected void onRootCommit(Charge before){
            if(!charge.equals(before)){
                previousJ=paidJ=0;meteredAt=-1;synchronize();
            }
        }
    };
    public EtchDryBed(BlockPos p,BlockState s){super(ContentRegistry.ETCHING_DRY_WORK.get(),p,s);}
    public boolean loaded(){return charge.loaded;}
    public Direction drive(){return charge.drive;}
    public Direction entry(){return charge.entry;}
    public boolean track(){return charge.track;}
    public long arrival(){return charge.arrival;}
    void fit(Direction drive){
        if(charge.drive()!=drive){charge=new Charge(charge.loaded(),charge.entry(),charge.track(),drive,charge.arrival());synchronize();}
    }
    public float travelJ(long now,float partial){
        float t=Math.clamp((now-meteredAt+partial)/10f,0,1);
        return (previousJ+(paidJ-previousJ)*t)/Electrical.ASSEMBLY_J;
    }
    boolean install(Direction drive,Direction entry,boolean fromTrack,long tick,TransactionContext tx){
        if(isRemoved()||loaded())return false;
        changes.updateSnapshots(tx);charge=new Charge(true,entry,fromTrack,drive,tick);return true;
    }
    boolean release(TransactionContext tx){
        if(isRemoved()||!loaded())return false;
        changes.updateSnapshots(tx);charge=new Charge(false,charge.entry,false,charge.drive,-1);return true;
    }
    void meter(int joules,long tick){
        if(!loaded())return;
        int next=Math.clamp(joules,0,Electrical.ASSEMBLY_J);
        if(next!=paidJ){previousJ=paidJ;paidJ=next;meteredAt=tick;synchronize();}
    }
    private void synchronize(){
        setChanged();
        if(level instanceof ServerLevel l){var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState state){
        if(level instanceof ServerLevel l&&loaded()){
            charge=EMPTY;Block.popResource(l,p,new ItemStack(ContentRegistry.ETCHED_CRYSTAL.get()));
            Block.popResource(l,p,new ItemStack(ContentRegistry.COPPER_STRIP.get(),2));
            Block.popResource(l,p,new ItemStack(ContentRegistry.SILICA_PLATE.get()));
        }
        super.preRemoveSideEffects(p,state);
    }
    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);o.putString("drive",drive().getSerializedName());
        if(loaded()){o.putBoolean("charge",true);o.putBoolean("track",track());o.putString("entry",entry().getSerializedName());
            o.putLong("arrival",arrival());o.putInt("previous_j",previousJ);o.putInt("paid_j",paidJ);o.putLong("metered",meteredAt);}
    }
    private static Direction dir(ValueInput i,String key){var d=Direction.byName(i.getStringOr(key,"north"));return d==null?Direction.NORTH:d;}
    @Override protected void loadAdditional(ValueInput i){
        super.loadAdditional(i);charge=new Charge(i.getBooleanOr("charge",false),dir(i,"entry"),i.getBooleanOr("track",false),
                dir(i,"drive"),i.getLongOr("arrival",-1));previousJ=i.getIntOr("previous_j",0);paidJ=i.getIntOr("paid_j",0);meteredAt=i.getLongOr("metered",-1);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){return saveWithoutMetadata(registries);}
}
