package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// The only position and contents of the paid-to-move specimen. Breaking
/// the line or putting the district to sleep cannot return an extra copy.
public final class PavilionSupply extends BlockEntity {
    public static final int STEP_J = 80;
    public static final int MOVE_TICKS = PowerWindow.TICKS;
    private ItemStack sample = ItemStack.EMPTY;
    private @Nullable BlockPos at, to, target;
    private long depart;
    private int paid, cursor;
    private boolean recall;
    private VoxelPlant.@Nullable Snapshot cached;
    private @Nullable PavilionRail fromCore, routes;
    private @Nullable PavilionDispatch global;
    private @Nullable BlockPos routeStart;
    private boolean cachedRecall;

    public PavilionSupply(BlockPos p,BlockState state){super(ContentRegistry.PAVILION_SUPPLY.get(),p,state);}

    static void wake(ServerLevel l,BlockPos p,int delay){
        var s=PowerCableBlock.loaded(l,p);
        if(s==null||!(s.getBlock() instanceof PavilionBlock.Head b))return;
        if(!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,delay);
    }
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel l)wake(l,worldPosition,2);
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l&&!sample.isEmpty()){
            // Put it at the broken dispatch point, not in a missing/unloaded chunk.
            Block.popResource(l,p,sample);sample=ItemStack.EMPTY;
        }
        super.preRemoveSideEffects(p,s);
    }

    private void refresh(VoxelPlant.Snapshot body){
        if(cached!=body){
            cached=body;fromCore=PavilionRail.from(body,worldPosition);
            routes=null;routeStart=null;global=null;
        }
    }
    PavilionDispatch dispatch(VoxelPlant.Snapshot body){
        refresh(body);
        if(global==null)global=PavilionDispatch.survey(body);
        return global;
    }
    public List<BlockPos> bays(VoxelPlant.Snapshot body){
        return level instanceof ServerLevel l?PavilionDispatch.active(l,body).bays(worldPosition):List.of();
    }
    private PavilionRail railFrom(VoxelPlant.Snapshot body,BlockPos start){
        refresh(body);
        var dispatch=level instanceof ServerLevel l?PavilionDispatch.active(l,body):PavilionDispatch.EMPTY;
        if(!dispatch.sectioned()&&start.equals(worldPosition)&&fromCore!=null)return fromCore;
        if(routes==null||!start.equals(routeStart)||recall!=cachedRecall){
            routes=PavilionRail.from(body,start,p->dispatch.mayEnter(worldPosition,p,recall));
            routeStart=start;cachedRecall=recall;
        }
        return routes;
    }

    private @Nullable ResourceHandler<ItemResource> source(ServerLevel l,boolean receiving){
        var s=getBlockState();var side=s.getValue(PavilionBlock.Head.FACING);var neighbor=worldPosition.relative(side);
        if(VoxelPlantBlock.joined(s,side)||!PowerCableBlock.activePosition(l,neighbor))return null;
        var container=l.getCapability(Capabilities.Item.BLOCK,neighbor,side.getOpposite());
        return container!=null?container:BeltPortTransfer.at(l,neighbor,side.getOpposite(),receiving);
    }

    private boolean load(ServerLevel l,VoxelPlant.Snapshot body,List<BlockPos> bays){
        if(bays.isEmpty()||PowerCableBlock.transfer(l,worldPosition,null,STEP_J,STEP_J,false)<=0)return false;
        var source=source(l,false);
        if(source==null)return false;
        var dispatch=PavilionDispatch.active(l,body);
        var orders=new java.util.HashMap<Item,Integer>();
        for(int i=0;i<bays.size();++i){
            int index=Math.floorMod(cursor+i,bays.size());var p=bays.get(index);
            if(SignalLanes.held(l,p)||!(TransportBlockEntity.present(l,p) instanceof AnalyzerEntity bay))continue;
            for(int slot=0;slot<source.size();++slot){
                var resource=source.getResource(slot);
                if(resource.isEmpty())continue;
                var one=resource.toStack(1);
                if(one.isEmpty()||!one.isComponentsPatchEmpty()||bay.deficit(l,one.getItem())<=0)continue;
                if(dispatch.sectioned()&&orders.computeIfAbsent(one.getItem(),item->localOpenStudy(l,dispatch,item))<=0)continue;
                try(var tx=Transaction.openRoot()){
                    if(source.extract(slot,resource,1,tx)!=1)continue;
                    tx.commit();
                }
                sample=one;target=p;at=worldPosition;to=null;
                cursor=(index+1)%bays.size();
                changed(l);
                return true;
            }
        }
        return false;
    }

    /// In a partitioned facility, charge and remove only a new request.
    /// An actual specimen already on a local cart or bench fills this same
    /// remaining demand; there is no second in-flight inventory to save.
    private static int localOpenStudy(ServerLevel level,PavilionDispatch dispatch,Item item){
        var ledger=ResearchLedger.get(level);
        int need=ledger.requested(item);
        for(var p:dispatch.owners().keySet()){
            if(TransportBlockEntity.present(level,p) instanceof AnalyzerEntity bay)need-=bay.available(ledger,item);
            if(need<=0)return 0;
        }
        for(var p:dispatch.intakes()){
            if(TransportBlockEntity.present(level,p) instanceof PavilionSupply supply
                    &&!supply.recall&&supply.sample.is(item)&&supply.target!=null&&p.equals(dispatch.owners().get(supply.target)))need--;
            if(need<=0)return 0;
        }
        return need;
    }

    void tick(ServerLevel l){
        if(!l.isAreaLoaded(worldPosition,2)){wake(l,worldPosition,20);return;}
        var s=VoxelPlant.read(l,worldPosition);
        var stamp=l.getGameTime();
        // A previously paid step can finish at the original endpoint. Its
        // actual rail must still exist there; then a new route can be planned.
        if(to!=null&&stamp-depart>=MOVE_TICKS){
            if(!s.formed()||at==null||!to.equals(railFrom(s,at).step(at,to))){
                // The far endpoint was removed while the trolley travelled.
                // Keep both the specimen and that paid stroke at the last
                // supported node; retrying a real next step will use it once.
                to=null;paid=STEP_J;changed(l);
                wake(l,worldPosition,20);return;
            }
            at=to;to=null;changed(l);
        }
        if(!s.formed()){
            if(!sample.isEmpty())wake(l,worldPosition,25);
            return;
        }
        var ledger=ResearchLedger.get(l);
        if(ledger.paused()&&!recall||SignalLanes.held(l,worldPosition)){
            wake(l,worldPosition,25);return;
        }
        if(to!=null){wake(l,worldPosition,(int)Math.clamp(MOVE_TICKS-stamp+depart,1,MOVE_TICKS));return;}
        var available=bays(s);
        if(sample.isEmpty()&&(ledger.tech()==null||!load(l,s,available))){wake(l,worldPosition,25);return;}
        var pos=at==null?worldPosition:at;
        var dest=target;
        boolean returning=recall||ledger.requested(sample.getItem())<=0||dest==null;
        if(returning)dest=worldPosition;
        if(!returning&&!available.contains(dest)){wake(l,worldPosition,20);return;}
        if(pos.equals(dest)){
            if(returning){
                var output=source(l,true);
                if(output!=null)try(var tx=Transaction.openRoot()){
                    var item=ItemResource.of(sample);boolean fit=false;
                    for(int slot=0;slot<output.size();slot++)if(output.insert(slot,item,1,tx)==1){fit=true;break;}
                    if(fit){tx.commit();finish(l);}
                }
            } else if(!SignalLanes.held(l,dest)&&TransportBlockEntity.present(l,dest) instanceof AnalyzerEntity bench
                    &&bench.receive(l,sample,true)){
                finish(l);
            }
            wake(l,worldPosition,10);return;
        }
        var next=railFrom(s,pos).step(pos,dest);
        if(next==null||crossing(l,s,next)){wake(l,worldPosition,20);return;}
        int bill=STEP_J-paid;
        int bought=bill<=0?0:PowerCableBlock.transfer(l,worldPosition,null,bill,STEP_J,true);
        paid+=bought;
        if(paid<STEP_J){
            if(bought>0)setChanged();
            wake(l,worldPosition,10);return;
        }
        paid=0;depart=stamp;to=next;
        changed(l);wake(l,worldPosition,MOVE_TICKS);
    }

    private boolean crossing(ServerLevel l,VoxelPlant.Snapshot body,BlockPos next){
        // Normally independent crews cannot meet. Protect the actual occupied
        // cells if the player joins two tracks while both are already loaded.
        for(var p:PavilionDispatch.active(l,body).intakes()){
            if(p.equals(worldPosition))continue;
            if(TransportBlockEntity.present(l,p) instanceof PavilionSupply other&&!other.sample.isEmpty()
                    &&(next.equals(other.at)||next.equals(other.to)))return true;
        }
        return false;
    }

    private void finish(ServerLevel l){
        sample=ItemStack.EMPTY;at=null;to=null;target=null;paid=0;recall=false;changed(l);
    }
    private void changed(ServerLevel l){
        setChanged();var state=getBlockState();l.sendBlockUpdated(worldPosition,state,state,Block.UPDATE_CLIENTS);
    }

    Component recover(ServerLevel l,net.minecraft.server.level.ServerPlayer worker){
        if(sample.isEmpty())return status(l,VoxelPlant.read(l,worldPosition));
        if(to==null&&at!=null&&at.equals(worldPosition)){
            var tool=sample;
            finish(l);
            worker.getInventory().placeItemBackInInventory(tool,net.minecraft.util.Prediction.SERVER_ONLY);
            return Component.translatable(PavilionBlock.KEY+"recovered",tool.getHoverName());
        }
        recall=true;setChanged();wake(l,worldPosition,2);
        return Component.translatable(PavilionBlock.KEY+"recall",sample.getHoverName());
    }

    Component status(ServerLevel l,VoxelPlant.Snapshot body){
        var routing=PavilionDispatch.active(l,body);
        int count=worldPosition.equals(body.core())?routing.owners().size():routing.bays(worldPosition).size();
        if(sample.isEmpty()&&routing.sharing().contains(worldPosition))
            return body.message().copy().append(" · ").append(Component.translatable(PavilionBlock.KEY+"shared_track"));
        if(sample.isEmpty()){
            var status=body.message().copy().append(" · ").append(Component.translatable(PavilionBlock.KEY+"ready",count));
            if(routing.sectioned())status.append(" · ").append(Component.translatable(PavilionBlock.KEY+"local_sections"));
            return status;
        }
        return body.message().copy().append(" · ").append(Component.translatable(PavilionBlock.KEY+"in_transit",
                count,sample.getHoverName(),at==null?worldPosition.toShortString():at.toShortString()));
    }

    public ItemStack parcel(){return sample;}
    public @Nullable BlockPos position(){return at;}
    public @Nullable BlockPos nextPosition(){return to;}
    public long departure(){return depart;}

    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);
        if(sample.isEmpty())return;
        o.store("parcel",ItemStack.CODEC,sample);
        if(at!=null)o.store("at",BlockPos.CODEC,at);
        if(to!=null)o.store("to",BlockPos.CODEC,to);
        if(target!=null)o.store("target",BlockPos.CODEC,target);
        o.putLong("depart",depart);o.putInt("paid",paid);o.putInt("cursor",cursor);
        if(recall)o.putBoolean("recall",true);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        if(in.getBooleanOr("display",false)){
            sample=in.read("item",Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional)
                    .map(i->i.getDefaultInstance()).orElse(ItemStack.EMPTY);
            at=in.getLong("where").map(BlockPos::of).orElse(null);
            to=in.getLong("next").map(BlockPos::of).orElse(null);
            depart=in.getLongOr("depart",0);
            return;
        }
        sample=in.read("parcel",ItemStack.CODEC).orElse(ItemStack.EMPTY);
        at=in.read("at",BlockPos.CODEC).orElse(null);
        to=in.read("to",BlockPos.CODEC).orElse(null);
        target=in.read("target",BlockPos.CODEC).orElse(null);
        depart=in.getLongOr("depart",0);paid=Math.clamp(in.getIntOr("paid",0),0,STEP_J);
        cursor=Math.max(0,in.getIntOr("cursor",0));
        recall=in.getBooleanOr("recall",false);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){
        var tag=new CompoundTag();tag.putBoolean("display",true);
        if(!sample.isEmpty())tag.putString("item",BuiltInRegistries.ITEM.getKey(sample.getItem()).toString());
        if(at!=null)tag.putLong("where",at.asLong());
        if(to!=null)tag.putLong("next",to.asLong());
        tag.putLong("depart",depart);
        return tag;
    }
}
