package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.HALL_PRESS_TRANSFER_ENTITY;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import org.jspecify.annotations.Nullable;

/// Transactional physical ownership. One actual parcel per roller, a
/// three-place intake nest for a real FOLD tool's component lot. The slide
/// only starts on commit and follows loaded ticks rather than wall time.
public final class PressBedSeat extends BlockEntity {
    private final ItemStack[] stock={ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY};
    private final PressDockSlide slide=new PressDockSlide();
    private PressDockSlide.@Nullable Pose receivedPose;
    private PressDockSlide.@Nullable Pose lastDrawnPose;
    private double lastDrawnProgress;
    private @Nullable Arrival pending;
    private @Nullable BlockPos prior,stagedDie;
    private int activeSlot=-1;
    private record Arrival(BlockPos from,int slot,int ticks){}
    private record Edit(List<ItemStack> held,@Nullable Arrival pending){}
    private final SnapshotJournal<Edit> journal=new SnapshotJournal<>() {
        @Override protected Edit createSnapshot(){return new Edit(nests(),pending);}
        @Override protected void revertToSnapshot(Edit before){
            for(int i=0;i<stock.length;i++)stock[i]=before.held().get(i);
            pending=before.pending();
        }
        @Override protected void onRootCommit(Edit before){
            if(pending!=null&&pending!=before.pending()&&level instanceof ServerLevel server){
                var ride=pending;
                pending=null;prior=ride.from().immutable();activeSlot=ride.slot();
                slide.begin(server.getGameTime(),ride.ticks());
            }
            if(stagedDie!=null&&slide.done()&&activeSlot>=0&&stock[activeSlot].isEmpty()){
                stagedDie=prior=null;activeSlot=-1;
            }
            publish();
        }
    };

    public PressBedSeat(BlockPos pos,BlockState s){super(HALL_PRESS_TRANSFER_ENTITY.get(),pos,s);}
    public boolean occupied(){for(var x:stock)if(!x.isEmpty())return true;return false;}
    public boolean occupiedMoving(){return !slide.done();}
    public PressDockSlide.Pose pose(){return receivedPose==null?slide.pose():receivedPose;}
    /// The client clock can correct its fractional tick backwards between two
    /// rendered frames. Only the same server-issued forward trip is monotonic;
    /// a new trip, paused pose or server correction always wins immediately.
    public double displayedProgress(double frameTime){
        var current=pose();
        double progress=current.progress(frameTime);
        if(current.equals(lastDrawnPose))progress=Math.max(lastDrawnProgress,progress);
        lastDrawnPose=current;lastDrawnProgress=progress;
        return progress;
    }
    public @Nullable BlockPos previous(){return prior;}
    public int movingSlot(){return activeSlot;}
    public BlockPos motionTarget(){return stagedDie==null?worldPosition:stagedDie;}
    public @Nullable BlockPos stagedDie(){return stagedDie;}
    /// Server-side occupancy uses paid progress, not the displayed time estimate.
    double authoritativeProgress(){
        var state=slide.state();
        return state.ticks()==0?1:state.elapsed()/(double)state.ticks();
    }
    double nextProgress(){
        var state=slide.state();
        return state.ticks()==0?1:Math.min(state.ticks(),state.elapsed()+1)/(double)state.ticks();
    }

    public ItemStack shown(int i){return i>=0&&i<stock.length?stock[i].copy():ItemStack.EMPTY;}
    /// The two real infeed pockets are recessed below the rolling deck.
    boolean occupiesDeck(){return !((PressBedTransferBlock)getBlockState().getBlock()).intake()
            ||occupiedMoving()||stagedDie!=null||!stock[0].isEmpty();}
    private int places(){return ((PressBedTransferBlock)getBlockState().getBlock()).intake()?3:1;}
    private List<ItemStack> nests(){return List.of(stock[0].copy(),stock[1].copy(),stock[2].copy());}
    public ResourceHandler<ItemResource> supplier(){return new Port(null,0,false,List.of());}
    public ResourceHandler<ItemResource> receiver(BlockPos from,int travel){return receiver(from,travel,List.of());}
    ResourceHandler<ItemResource> receiver(BlockPos from,int travel,List<Item> bill){
        return new Port(from.immutable(),travel,true,bill.size()>1?List.copyOf(bill):List.of());
    }

    /// The chosen billet travels over the real short throat into the mold
    /// before the mold can acquire its lot. The intake retains the single
    /// real piece during that transition (not a duplicate traveling sprite).
    boolean stageFeed(ServerLevel level,BlockPos die,List<Item> needed,int ticks){
        if(stagedDie!=null)return stagedDie.equals(die)&&slide.done();
        if(!slide.done()||needed.isEmpty()||!((PressBedTransferBlock)getBlockState().getBlock()).intake()
                ||worldPosition.distManhattan(die)!=1)return false;
        int used=0,billet=-1;
        for(var material:needed){
            int candidate=-1;
            for(int i=0;i<places();i++)if((used&(1<<i))==0&&stock[i].is(material)){
                candidate=i;break;
            }
            if(candidate<0)return false;
            if(billet<0)billet=candidate;
            used|=1<<candidate;
        }
        if(!slide.begin(level.getGameTime(),ticks))return false;
        activeSlot=billet;prior=worldPosition.immutable();stagedDie=die.immutable();publish();
        return false;
    }

    void advance(ServerLevel level,boolean clear){
        if(slide.done())return;
        var before=slide.pose();int paid=slide.progressQ();
        long now=level.getGameTime();
        if(clear)slide.tick(now,true);
        else if(before.duration()>0)slide.restore(slide.state(),now);
        if(slide.progressQ()!=paid)setChanged();
        if(slide.done()&&stagedDie==null){activeSlot=-1;prior=null;}
        if(!before.equals(slide.pose()))publish();
    }
    private void publish(){
        setChanged();
        if(level instanceof ServerLevel l&&!isRemoved()){
            var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);
        }
    }

    private final class Port implements ResourceHandler<ItemResource> {
        final @Nullable BlockPos from;final int travel;final boolean into;final List<Item> bill;
        Port(@Nullable BlockPos from,int travel,boolean into,List<Item> bill){
            this.from=from;this.travel=travel;this.into=into;this.bill=bill;
        }
        @Override public int size(){return places();}
        private boolean slot(int i){return i>=0&&i<size();}
        @Override public ItemResource getResource(int i){
            return slot(i)&&!stock[i].isEmpty()&&(slide.done()||activeSlot!=i)?ItemResource.of(stock[i]):ItemResource.EMPTY;
        }
        @Override public long getAmountAsLong(int i){return getResource(i).isEmpty()?0:1;}
        @Override public long getCapacityAsLong(int i,ItemResource item){return slot(i)&&!item.isEmpty()?1:0;}
        @Override public boolean isValid(int i,ItemResource item){
            if(!into||getCapacityAsLong(i,item)!=1)return false;
            if(bill.isEmpty())return true; // Keep the normal flat-press route unchanged.
            // A mixed lot reserves the lowered side seats first. This keeps
            // the central throat clear until the complete lot can be clamped.
            if(i==0&&(stock[1].isEmpty()||stock[2].isEmpty()))return false;
            var type=item.getItem();
            long requested=bill.stream().filter(need->need==type).count();
            if(requested==0)return false;
            for(var held:stock)if(held.is(type)&&--requested==0)return false;
            return true;
        }
        @Override public int insert(int i,ItemResource item,int amount,TransactionContext tx){
            if(amount<=0||!isValid(i,item)||!stock[i].isEmpty()||!slide.done()||pending!=null||stagedDie!=null||
                    from==null||travel<=0||worldPosition.distManhattan(from)!=1)return 0;
            journal.updateSnapshots(tx);
            stock[i]=item.toStack(1);pending=new Arrival(from,i,travel);
            return 1;
        }
        @Override public int extract(int i,ItemResource item,int amount,TransactionContext tx){
            if(into||amount<=0||item.isEmpty()||!item.equals(getResource(i)))return 0;
            journal.updateSnapshots(tx);stock[i]=ItemStack.EMPTY;return 1;
        }
    }

    enum Recovery { EMPTY, IN_TRANSIT, LIVE, TAKEN }

    /// Match the existing mechanical arm's empty-hand recovery. This is
    /// one real settled part; owned transit or outstanding die hand-off
    /// cannot be emptied as if they were an ordinary accessible slot.
    Recovery recover(ServerLevel world,net.minecraft.server.level.ServerPlayer player){
        if(world!=level||isRemoved()||!MachineHints.handsEmpty(player))return Recovery.EMPTY;
        if(pending!=null||occupiedMoving()||stagedDie!=null||
                net.neoforged.neoforge.transfer.transaction.Transaction.getLifecycle()
                        !=net.neoforged.neoforge.transfer.transaction.Transaction.Lifecycle.NONE)return Recovery.IN_TRANSIT;
        var seat=getBlockState();
        if(seat.getValue(PressBedTransferBlock.FITTED)){
            var shape=VoxelPlant.read(world,worldPosition);
            var cabinet=shape.core();
            if(shape.formed()&&(cabinet==null||!world.hasNeighborSignal(cabinet)))return Recovery.LIVE;
        }
        for(int slot=0;slot<places();slot++){
            if(stock[slot].isEmpty())continue;
            var actual=stock[slot];
            stock[slot]=ItemStack.EMPTY;
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,actual);
            player.getInventory().setChanged();publish();
            return Recovery.TAKEN;
        }
        return Recovery.EMPTY;
    }

    @Override public void preRemoveSideEffects(BlockPos p,BlockState state){
        if(level instanceof ServerLevel l)for(var item:stock)if(!item.isEmpty())
            Containers.dropItemStack(l,p.getX()+.5,p.getY()+.47,p.getZ()+.5,item);
        super.preRemoveSideEffects(p,state);
    }

    @Override protected void saveAdditional(ValueOutput n){
        super.saveAdditional(n);
        n.store("stock",ItemStack.OPTIONAL_CODEC.listOf(),nests());
        if(prior!=null)n.putLong("prior",prior.asLong());
        if(stagedDie!=null)n.putLong("staged_die",stagedDie.asLong());
        n.putInt("slide_slot",activeSlot);n.putInt("ride",slide.state().ticks());n.putInt("elapsed",slide.state().elapsed());
    }
    @Override protected void loadAdditional(ValueInput n){
        super.loadAdditional(n);loadStock(n);
        receivedPose=n.getLong("shown_at").map(at->new PressDockSlide.Pose(n.getIntOr("shown_from",0),
                n.getIntOr("shown_to",0),at,n.getIntOr("shown_duration",0))).orElse(null);
        var ticks=n.getIntOr("ride",0);var elapsed=n.getIntOr("elapsed",0);
        slide.restore(new PressDockSlide.State(ticks,elapsed),0);
        if(slide.done()&&stagedDie==null||activeSlot<0||activeSlot>=places()||stock[activeSlot].isEmpty()||prior==null){
            prior=stagedDie=null;activeSlot=-1;slide.restore(new PressDockSlide.State(0,0),0);
        }
    }
    private void loadStock(ValueInput n){
        for(int i=0;i<stock.length;i++)stock[i]=ItemStack.EMPTY;
        var held=n.read("stock",ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
        for(int i=0;i<Math.min(places(),held.size());i++)stock[i]=held.get(i).copyWithCount(1);
        prior=n.getLong("prior").map(BlockPos::of).orElse(null);
        stagedDie=n.getLong("staged_die").map(BlockPos::of).orElse(null);
        activeSlot=n.getIntOr("slide_slot",-1);
    }
    /// An already reserved infeed can physically enter the die before the
    /// die acquires it. Block only edits that would strand that actual parcel.
    static boolean stagedAt(ServerLevel level,BlockPos die){
        for(var side:net.minecraft.core.Direction.Plane.HORIZONTAL){
            if(TransportBlockEntity.present(level,die.relative(side)) instanceof PressBedSeat feed
                    &&die.equals(feed.stagedDie())&&feed.occupied())return true;
        }
        return false;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){
        var out=net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,r);
        out.store("stock",ItemStack.OPTIONAL_CODEC.listOf(),nests());
        if(prior!=null)out.putLong("prior",prior.asLong());
        if(stagedDie!=null)out.putLong("staged_die",stagedDie.asLong());
        out.putInt("slide_slot",activeSlot);
        out.putInt("ride",slide.state().ticks());out.putInt("elapsed",slide.state().elapsed());
        out.putLong("shown_at",slide.pose().at());out.putInt("shown_from",slide.pose().prevQ());
        out.putInt("shown_to",slide.pose().nowQ());out.putInt("shown_duration",slide.pose().duration());
        return out.buildResult();
    }
}
