package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

public final class EtchLinkStore extends BlockEntity implements ResourceHandler<ItemResource> {
    private boolean occupied;
    private long receivedAt = -1;
    private Direction enteredFrom = Direction.NORTH;
    private boolean fromCenter;
    private boolean hoistDrop;
    public boolean hoistDrop(){return hoistDrop;}
    public long receivedAt(){return receivedAt;}
    public Direction enteredFrom(){return enteredFrom;}
    public boolean fromCenter(){return fromCenter;}
    /// A provisional quote must not let the next station consume a real
    /// wafer before it has crossed the face and reached this turning table.
    boolean settled(long now){return occupied&&(receivedAt<0||now-receivedAt>=io.github.tki_sor.veilmatics.simulation.PowerWindow.TICKS);}

    private record Receipt(boolean hasWafer,boolean fromHoist){}
    private final SnapshotJournal<Receipt> ledger=new SnapshotJournal<>(){
        @Override protected Receipt createSnapshot(){return new Receipt(occupied,hoistDrop);}
        @Override protected void revertToSnapshot(Receipt old){occupied=old.hasWafer;hoistDrop=old.fromHoist;}
        @Override protected void onRootCommit(Receipt old){
            if(old.hasWafer==occupied)return;
            if (occupied && level instanceof ServerLevel server) {
                receivedAt = server.getGameTime();
                enteredFrom = EtchLinkBlock.input(getBlockState());
                var from = PowerCableBlock.loaded(server, worldPosition.relative(enteredFrom));
                fromCenter = !hoistDrop && from != null && (from.getBlock() instanceof EtchLinkBlock || from.getBlock() instanceof EtchDiverter);
            }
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
        ledger.updateSnapshots(tx);occupied=insert;hoistDrop=false;return 1;
    }
    /// Same transaction as the overhead release. A failed tailings insert must
    /// roll this receipt back along with the physical wafer.
    void fromHoist(TransactionContext tx){
        if(occupied){ledger.updateSnapshots(tx);hoistDrop=true;}
    }
    private void display(){
        if(level instanceof ServerLevel l){
            var s=PowerCableBlock.loaded(l,worldPosition);
            if(s!=null&&s.hasProperty(EtchLinkBlock.LOADED)&&s.getValue(EtchLinkBlock.LOADED)!=occupied)
                l.setBlock(worldPosition,s.setValue(EtchLinkBlock.LOADED,occupied),Block.UPDATE_CLIENTS);
        }
    }
    @Override public void onLoad(){super.onLoad();display();}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);if(occupied){
            o.putBoolean("crystal",true);o.putLong("arrival",receivedAt);
            o.putString("entry",enteredFrom.getSerializedName());o.putBoolean("center",fromCenter);o.putBoolean("hoist",hoistDrop);
        }}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);occupied=i.getBooleanOr("crystal",false);
        receivedAt=i.getLongOr("arrival",-1);
        var d=Direction.byName(i.getStringOr("entry","north"));
        enteredFrom=d==null?Direction.NORTH:d;
        fromCenter=i.getBooleanOr("center",false);hoistDrop=i.getBooleanOr("hoist",false);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
        var tag=new CompoundTag();
        if(occupied){tag.putBoolean("crystal",true);tag.putLong("arrival",receivedAt);
            tag.putString("entry",enteredFrom.getSerializedName());tag.putBoolean("center",fromCenter);tag.putBoolean("hoist",hoistDrop);}
        return tag;
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(occupied&&level instanceof ServerLevel l){
            occupied=false;Block.popResource(l,pos,new ItemStack(ContentRegistry.ETCHED_CRYSTAL.get()));
        }
        super.preRemoveSideEffects(pos,state);
    }
}
