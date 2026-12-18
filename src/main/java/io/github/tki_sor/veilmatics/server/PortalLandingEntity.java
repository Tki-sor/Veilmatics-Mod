package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

public final class PortalLandingEntity extends BlockEntity implements PortalReceiving {
    private ItemStack parcel=ItemStack.EMPTY;
    private final SnapshotJournal<ItemStack> shipment=new SnapshotJournal<>() {
        @Override protected ItemStack createSnapshot(){return parcel;}
        @Override protected void revertToSnapshot(ItemStack before){parcel=before;}
        @Override protected void onRootCommit(ItemStack before){
            if(getLevel() instanceof ServerLevel l && before!=parcel)publish(l);
        }
    };

    public PortalLandingEntity(BlockPos p,BlockState s){super(ContentRegistry.PORTAL_LANDING_ENTITY.get(),p,s);}

    static @Nullable Direction exposed(ServerLevel l,BlockPos p){
        if(!TransportBlockEntity.available(l,p) || !(l.getBlockState(p).getBlock() instanceof PortalLandingBlock))return null;
        var shape=VoxelPlant.read(l,p);
        var part=shape.formed() && "precision".equals(shape.family()) ? shape.parts().get(p) : null;
        if(part==null || !PortalLandingBlock.ROLE.equals(part.role()))return null;
        var out=part.state().getValue(PortalLandingBlock.FACING);
        return part.exposed(out)?out:null;
    }

    public static boolean offer(ServerLevel l,BlockPos p,ItemStack one,boolean commit){
        if(one.getCount()!=1 || exposed(l,p)==null || !(TransportBlockEntity.present(l,p) instanceof PortalLandingEntity dock)
                || dock.isRemoved() || dock.hasParcel() || dock.shipment.isInTransaction()
                || Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        if(commit){
            dock.parcel=one.copy();
            dock.publish(l);
            dock.wake(l,1);
        }
        return true;
    }

    @Override public boolean receiveFromGantry(ItemStack one,boolean commit){
        return getLevel() instanceof ServerLevel l && offer(l,worldPosition,one,commit);
    }
    boolean hasParcel(){return !parcel.isEmpty();}
    Component parcelName(){return parcel.getHoverName();}

    private void publish(ServerLevel l){
        if(isRemoved() || TransportBlockEntity.present(l,worldPosition)!=this)return;
        setChanged();
        var s=getBlockState();
        if(s.getValue(PortalLandingBlock.LOADED)!=hasParcel()){
            l.setBlock(worldPosition,s.setValue(PortalLandingBlock.LOADED,hasParcel()),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private void wake(ServerLevel l,int delay){
        if(!isRemoved() && getBlockState().getBlock() instanceof PortalLandingBlock block)
            l.scheduleTick(worldPosition,block,delay);
    }

    void flush(ServerLevel l){
        if(!hasParcel() || isRemoved())return;
        var out=exposed(l,worldPosition);
        if(out!=null && !SignalLanes.held(l,worldPosition) && Transaction.getLifecycle()==Transaction.Lifecycle.NONE)
            ship(l,out);
        if(hasParcel())wake(l,10);
    }

    private void ship(ServerLevel l,Direction out){
        var target=worldPosition.relative(out);
        if(!TransportBlockEntity.available(l,target))return;
        var dockSide=out.getOpposite();
        var h=BeltPortTransfer.at(l,target,dockSide,true);
        if(h==null)h=l.getCapability(Capabilities.Item.BLOCK,target,dockSide);
        if(h==null)return;
        var item=ItemResource.of(parcel);
        try(var tx=Transaction.openRoot()){
            for(int slot=0;slot<h.size();slot++) {
                if(h.insert(slot,item,1,tx)!=1)continue;
                if(isRemoved() || exposed(l,worldPosition)!=out)return;
                shipment.updateSnapshots(tx);
                parcel=ItemStack.EMPTY;
                tx.commit();
                return;
            }
        }
    }

    boolean recover(ServerPlayer actor){
        if(!hasParcel() || shipment.isInTransaction() || !(getLevel() instanceof ServerLevel l))return false;
        var one=parcel;
        parcel=ItemStack.EMPTY;
        actor.getInventory().placeItemBackInInventory(one,Prediction.SERVER_ONLY);
        publish(l);
        return true;
    }

    @Override public void onLoad(){
        super.onLoad();
        if(getLevel() instanceof ServerLevel l && hasParcel())wake(l,1);
    }

    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(getLevel() instanceof ServerLevel l && hasParcel()){
            var one=parcel;parcel=ItemStack.EMPTY;
            Block.popResource(l,p,one);
        }
        super.preRemoveSideEffects(p,s);
    }

    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        parcel=in.read("real_gantry_piece",ItemStack.CODEC).filter(one->one.getCount()==1).orElse(ItemStack.EMPTY);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(hasParcel())out.store("real_gantry_piece",ItemStack.CODEC,parcel);
    }
}
