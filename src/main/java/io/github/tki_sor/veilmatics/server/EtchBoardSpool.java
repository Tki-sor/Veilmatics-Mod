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

/// Only this real gate may deliver the boards stored after a paid stroke.
public final class EtchBoardSpool extends BlockEntity implements ResourceHandler<ItemResource> {
    private int boards;
    private final SnapshotJournal<Integer> ledger=new SnapshotJournal<>(){
        @Override protected Integer createSnapshot(){return boards;}
        @Override protected void revertToSnapshot(Integer old){boards=old;}
        @Override protected void onRootCommit(Integer old){if(old!=boards)setChanged();}
    };
    public EtchBoardSpool(BlockPos p,BlockState s){super(ContentRegistry.ETCH_BOARD_SPOOL.get(),p,s);}
    private static ItemResource circuit(){return ItemResource.of(ContentRegistry.CONTROL_CIRCUIT.get());}
    @Override public int size(){return 1;}
    @Override public ItemResource getResource(int slot){return getAmountAsLong(slot)>0?circuit():ItemResource.EMPTY;}
    @Override public long getAmountAsLong(int slot){return slot==0&&!isRemoved()?boards:0;}
    @Override public long getCapacityAsLong(int slot,ItemResource item){return isValid(slot,item)?2:0;}
    @Override public boolean isValid(int slot,ItemResource item){return slot==0&&!isRemoved()&&circuit().equals(item);}
    @Override public int insert(int slot,ItemResource item,int n,TransactionContext tx){
        if(n<=0||!isValid(slot,item))return 0;
        int count=Math.min(n,2-boards);if(count<=0)return 0;
        ledger.updateSnapshots(tx);boards+=count;return count;
    }
    @Override public int extract(int slot,ItemResource item,int n,TransactionContext tx){
        if(n<=0||!isValid(slot,item))return 0;
        int count=Math.min(n,boards);if(count<=0)return 0;
        ledger.updateSnapshots(tx);boards-=count;return count;
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);if(boards>0)o.putInt("board_count",boards);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);boards=Math.clamp(i.getIntOr("board_count",0),0,2);}
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(boards>0&&level instanceof ServerLevel server){
            Block.popResource(server,p,new ItemStack(ContentRegistry.CONTROL_CIRCUIT.get(),boards));
            boards=0;
        }
        super.preRemoveSideEffects(p,s);
    }
}
