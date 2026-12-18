package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

public final class EtchLinkStore extends BlockEntity implements ResourceHandler<ItemResource> {
    private boolean occupied;
    private final SnapshotJournal<Boolean> ledger=new SnapshotJournal<>(){
        @Override protected Boolean createSnapshot(){return occupied;}
        @Override protected void revertToSnapshot(Boolean old){occupied=old;}
        @Override protected void onRootCommit(Boolean old){
            if(old==occupied)return;
            setChanged();display();
        }
    };
    public EtchLinkStore(BlockPos p,BlockState s){super(ContentRegistry.ETCHING_TRANSFER_STOCK.get(),p,s);}
    private static ItemResource crystal(){return ItemResource.of(ContentRegistry.ETCHED_CRYSTAL.get());}
    @Override public int size(){return 1;}
    @Override public ItemResource getResource(int slot){return getAmountAsLong(slot)>0?crystal():ItemResource.EMPTY;}
    @Override public long getAmountAsLong(int slot){return !isRemoved()&&slot==0&&occupied?1:0;}
    @Override public long getCapacityAsLong(int slot,ItemResource item){return isValid(slot,item)?1:0;}
    @Override public boolean isValid(int slot,ItemResource item){return !isRemoved()&&slot==0&&crystal().equals(item);}
    @Override public int insert(int slot,ItemResource item,int n,TransactionContext tx){
        return change(slot,item,n,tx,true);
    }
    @Override public int extract(int slot,ItemResource item,int n,TransactionContext tx){
        return change(slot,item,n,tx,false);
    }
    private int change(int slot,ItemResource item,int n,TransactionContext tx,boolean insert){
        if(n<=0||!isValid(slot,item)||occupied==insert)return 0;
        ledger.updateSnapshots(tx);occupied=insert;return 1;
    }
    private void display(){
        if(level instanceof ServerLevel l){
            var s=PowerCableBlock.loaded(l,worldPosition);
            if(s!=null&&s.hasProperty(EtchLinkBlock.LOADED)&&s.getValue(EtchLinkBlock.LOADED)!=occupied)
                l.setBlock(worldPosition,s.setValue(EtchLinkBlock.LOADED,occupied),Block.UPDATE_CLIENTS);
        }
    }
    @Override public void onLoad(){super.onLoad();display();}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);if(occupied)o.putBoolean("crystal",true);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);occupied=i.getBooleanOr("crystal",false);}
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(occupied&&level instanceof ServerLevel l){
            occupied=false;Block.popResource(l,pos,new ItemStack(ContentRegistry.ETCHED_CRYSTAL.get()));
        }
        super.preRemoveSideEffects(pos,state);
    }
}
