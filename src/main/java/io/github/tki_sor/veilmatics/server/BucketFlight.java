package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.simulation.BucketCircuit;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// Flight cells remain private to this chain until a real receiver commits. Replacing
/// rails, losing power or reloading a chunk never converts in-flight cargo into a new input.
public final class BucketFlight extends BlockEntity {
    public static final TagKey<Item> BULK=TagKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("veilmatics","bucket_elevator_bulk"));
    private static final int FIT=0,READY=1,RUN=2,POWER=3,BLOCKED=4,RESTORE=5,POUR=6,SWEEP=7;
    private static final String[] LABEL={"fit","idle","running","power","blocked","restore","pour","sweep"};
    private int flightHeight,travel,credit,state;
    private BucketAssembly installation;
    private static final int DRIVE_LIMIT=200;
    private int[] view=new int[0];private long time;
    private NonNullList<ItemStack> cells=NonNullList.withSize(BucketCircuit.MAX_HEIGHT+1,ItemStack.EMPTY);
    public BucketFlight(BlockPos p,BlockState s){super(BUCKET_FLIGHT.get(),p,s);}
    public int visibleHeight(){return state==FIT||state==RESTORE?0:flightHeight;}
    public int[] marks(){return view;}
    public float shownTravel(long t,float partial){return travel+(state==RUN?Math.clamp(t-time+partial,0f,41f):0f);}
    public int carried(){int n=0;for(var cell:cells)n+=cell.getCount();return n;}
    public Component status(){if(state==SWEEP&&installation!=null&&level!=null)
        return BucketAssembly.withClearance(installation,level,worldPosition,PowerCableBlock.loaded(level,worldPosition.below())).hint();
        if(state==FIT&&installation!=null)return installation.hint();return Component.translatable("status.veilmatics.bucket_elevator."+LABEL[state],flightHeight,carried());}
    void invalidate(ServerLevel l){installation=null;l.scheduleTick(worldPosition,getBlockState().getBlock(),1);}
    @Override public void onLoad(){super.onLoad();if(level instanceof ServerLevel l)invalidate(l);}
    private @Nullable ResourceHandler<ItemResource> port(ServerLevel l,BlockPos p,Direction f,boolean put){
        var q=p.relative(f);if(!TransportBlockEntity.available(l,q))return null;
        var side=f.getOpposite();var b=BeltPortTransfer.at(l,q,side,put);return b!=null?b:l.getCapability(Capabilities.Item.BLOCK,q,side);
    }
    private boolean load(ServerLevel l,int cell){
        var h=port(l,worldPosition,getBlockState().getValue(PalletFrameBlock.FACE),false);
        if(h==null||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        try(var tx=Transaction.openRoot()){
            for(int s=0;s<h.size();s++){
                var sample=h.getResource(s);if(sample.isEmpty()||!sample.toStack(1).is(BULK))continue;
                int n=h.extract(s,sample,Math.min(BucketCircuit.CAPACITY,sample.toStack(1).getMaxStackSize()),tx);
                if(n<=0)continue;
                cells.set(cell,sample.toStack(n));setChanged();tx.commit();return true;
            }
        }return false;
    }
    private boolean unload(ServerLevel l,BlockPos top,int cell){
        var piece=cells.get(cell);if(piece.isEmpty())return true;
        var f=l.getBlockState(top).getValue(PalletFrameBlock.FACE);
        if(TransportBlockEntity.present(l,top.relative(f)) instanceof TransportBlockEntity chute && chute.getBlockState().is(CHUTE.get())){
            var one=piece.copyWithCount(1);if(!chute.bucketMouth(l,top,f,one,false))return false;
            cells.set(cell,piece.copyWithCount(piece.getCount()-1));setChanged();
            if(!chute.bucketMouth(l,top,f,one,true)){cells.set(cell,piece);setChanged();return false;}
            return true;
        }
        var h=port(l,top,f,true);
        if(h==null||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        try(var tx=Transaction.openRoot()){
            var sample=ItemResource.of(piece);int n=0;
            for(int s=0;s<h.size()&&n<piece.getCount();s++)n+=h.insert(s,sample,piece.getCount()-n,tx);
            if(n==0)return false;
            cells.set(cell,piece.copyWithCount(piece.getCount()-n));setChanged();tx.commit();return true;
        }
    }
    void step(ServerLevel l){
        int next=advance(l),prior=state;state=next;
        if(state!=prior||dirty||state==RUN&&l.getGameTime()-time>=40){
            dirty=false;time=l.getGameTime();l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }
        if(!isRemoved())l.scheduleTick(worldPosition,getBlockState().getBlock(),state==RUN||state==POWER||state==POUR?1:state==BLOCKED?4:10);
    }
    private boolean dirty;
    private int advance(ServerLevel l){
        if(installation==null||installation.cause()==BucketAssembly.Cause.OFFLINE)
            installation=BucketAssembly.scan(worldPosition,p->l.isOutsideBuildHeight(p)?net.minecraft.world.level.block.Blocks.AIR.defaultBlockState():PowerCableBlock.loaded(l,p));
        if(!installation.complete())return FIT;
        int installed=installation.height();
        if(BucketAssembly.tailBlocked(l,worldPosition,PowerCableBlock.loaded(l,worldPosition.below())))return SWEEP;
        if(installed!=flightHeight){
            if(carried()>0)return RESTORE;
            flightHeight=installed;travel=0;credit=0;dirty=true;setChanged();
        }
        var path=new BucketCircuit(flightHeight);var head=worldPosition.above(flightHeight);
        var st=PowerCableBlock.loaded(l,head);
        if(st==null||!st.is(BUCKET_ELEVATOR_HEAD.get())){installation=null;return FIT;}
        int unload=path.atStation(travel,path.top());
        if(unload>=0&&!cells.get(unload).isEmpty()){
            // The backstop holds a loaded bucket at the lip. Replacing a full receiver
            // during a power cut must not tip its contents before the drive can move.
            int tipWork=BucketCircuit.stepWork(0)-credit;
            if(tipWork>0&&PowerCableBlock.transfer(l,head,null,tipWork,DRIVE_LIMIT,false)<tipWork)return POWER;
            boolean accepted=unload(l,head,unload);if(accepted)dirty=true;
            if(!cells.get(unload).isEmpty()){
                // Tipping into a one-parcel chute is normal operation, not an alarm.
                // Wait for its actual transit timer; once that parcel is held at its
                // exit without a receiver it is a genuine downstream obstruction.
                if(accepted)return POUR;
                var q=head.relative(st.getValue(PalletFrameBlock.FACE));
                if(TransportBlockEntity.present(l,q) instanceof TransportBlockEntity chute&&chute.getBlockState().is(CHUTE.get())
                    &&chute.hasCargo()&&!chute.waitingForOutput(l.getGameTime()))return POUR;
                return BLOCKED;
            }
        }
        int load=path.atStation(travel,0);
        if(load>=0&&cells.get(load).isEmpty()&&load(l,load))dirty=true;
        if(load>=0&&carried()==0)return READY;
        int ascending=0;
        for(int b=0;b<path.buckets();b++)if(path.ascending(travel,b))ascending+=cells.get(b).getCount();
        // The existing chain hoist bills 100 J empty / 500 J full per metre.
        int required=BucketCircuit.stepWork(ascending);
        if(credit<required){int n=PowerCableBlock.transfer(l,head,null,Math.min(DRIVE_LIMIT,required-credit),DRIVE_LIMIT,true);if(n>0){credit+=n;setChanged();}}
        if(credit<required)return POWER;
        credit-=required;travel=(travel+1)%path.period();setChanged();return RUN;
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState st){
        if(level instanceof ServerLevel l)for(int i=0;i<cells.size();i++){var goods=cells.set(i,ItemStack.EMPTY);if(!goods.isEmpty())Block.popResource(l,pos,goods);}
        super.preRemoveSideEffects(pos,st);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider regs){
        var t=new CompoundTag();int[] mark=new int[flightHeight==0?0:flightHeight+1];
        for(int i=0;i<mark.length;i++){var c=cells.get(i);mark[i]=c.isEmpty()?0:(BuiltInRegistries.ITEM.getId(c.getItem())<<3)|c.getCount();}
        t.putIntArray("bucket_marks",mark);t.putInt("height",flightHeight);t.putInt("travel",travel);t.putInt("state",state);t.putLong("time",level==null?0:level.getGameTime());return t;
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);ContainerHelper.saveAllItems(o,cells);o.putInt("height",flightHeight);o.putInt("travel",travel);o.putInt("credit",credit);}
    @Override protected void loadAdditional(ValueInput i){
        flightHeight=Math.clamp(i.getIntOr("height",0),0,BucketCircuit.MAX_HEIGHT);if(flightHeight<BucketCircuit.MIN_HEIGHT)flightHeight=0;
        travel=flightHeight>0?Math.floorMod(i.getIntOr("travel",0),new BucketCircuit(flightHeight).period()):0;
        var visual=i.getIntArray("bucket_marks");
        if(visual.isPresent()){var a=visual.get();view=a.length==flightHeight+1?a:new int[0];state=Math.clamp(i.getIntOr("state",0),0,SWEEP);time=i.getLongOr("time",0);return;}
        super.loadAdditional(i);installation=null;cells=NonNullList.withSize(BucketCircuit.MAX_HEIGHT+1,ItemStack.EMPTY);ContainerHelper.loadAllItems(i,cells);credit=Math.max(0,i.getIntOr("credit",0));
    }
}
