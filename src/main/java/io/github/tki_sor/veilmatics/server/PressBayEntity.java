package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.PressRamTravel;
import java.util.HashMap;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// One physical workpiece, never recreated on a power pause or after a shell
/// edit. The die keeps paid work even when its former ram is disconnected.
public final class PressBayEntity extends BlockEntity {
    public enum Phase{IDLE,QUEUED,WORKING,BLOCKED,OFFLINE,STARVED,OBSTRUCTION,CHANGED,STOPPED,SHORT_STROKE}
    private boolean formingDie;
    private PressDieWork operation=PressDieWork.FLAT;
    private List<ItemStack> heldParts=List.of();
    // Deferred product item is resolved only when a level actually needs it.
    private ItemStack workpiece=ItemStack.EMPTY;
    private int work,span,mounted,issuedFrom,travel=PressRamTravel.TICKS;
    private boolean moving,grid,shaftDrive;
    @Nullable private BlockPos owner,shaftPort;
    @Nullable private Direction drivenFace;
    private record SupplyKey(BlockPos pos, Direction side){}
    private static final class SupplyPaths {
        long tick=Long.MIN_VALUE;
        final HashMap<SupplyKey,Boolean> ready=new HashMap<>();
    }
    private static final WeakHashMap<ServerLevel,SupplyPaths> GRID=new WeakHashMap<>();
    private long clientAt,shaftTick,advancedAt=Long.MIN_VALUE;
    private int shaft=-1,turn;
    private Phase phase=Phase.OFFLINE;
    @Nullable private BlockPos ram;
    @Nullable private BlockPos portalOwner;
    private long portalCohort;
    // A new bed at the same world position is not the old load-bearing seat.
    private long portalIdentity;
    private boolean underCrosshead;
    private @Nullable Direction visualFeed;
    private boolean visualLocator;
    private int visualMouths=-1;

    /// Presentation only. The real locator follows the exact paid die and
    /// input face, not an inferred midpoint between two neighboring stations.
    public @Nullable Direction locatorFeed(){return visualFeed;}
    public boolean locatorRaised(){return visualLocator;}

    /// Existing client preview uses the actual two machine faces from this
    /// bed. A raw, untracked or older packet isn't evidence of default ports.
    public PressBedRoute.@Nullable Die previewMouths(){return PressBedRoute.Die.unpackMouths(worldPosition,visualMouths);}
    public PressBayEntity(BlockPos p,BlockState st){super(HALL_PRESS_BED_ENTITY.get(),p,st);}
    public int paid(){return work;}
    public int strokeSpan(){return mounted;}
    public boolean motionPending(){return travel<PressRamTravel.TICKS;}
    public int travelledTicks(){return travel;}
    public float poseWork(float tick,boolean interpolate){
        float elapsed=travel;
        if(interpolate&&moving)elapsed+=Math.max(0,tick);
        return PressRamTravel.work(issuedFrom,work,elapsed);
    }
    void mount(int s){if(mounted!=s){mounted=s;if(s==0)shaft=-1;sync();}}
    public Phase phase(){return phase;}
    public long sampleTick(){return clientAt;}
    public PressDieWork job(){return workpiece.isEmpty()?(formingDie?PressDieWork.CROWN:PressDieWork.FLAT):operation;}
    public boolean hasFormingDie(){return formingDie;}
    public boolean underCrosshead(){return underCrosshead;}
    long portalCohort(){return portalCohort;}
    long portalIdentity(){return portalIdentity;}
    public int visibleCount(){return workpiece.getCount();}
    public int stockKind(){return workpiece.isEmpty()?0:(finished()?2:1)+(operation==PressDieWork.CROWN?2:0);}
    public boolean matches(PressHallPlan.Bay b){return work==0||b.ram().equals(ram)&&span==b.span();}
    public boolean finished(){return !workpiece.isEmpty()&&workpiece.is(operation.product());}
    boolean fitTool(ServerPlayer player,ItemStack tool){
        if(formingDie||!workpiece.isEmpty()||!tool.is(FORMING_DIE_ITEM.get())||!tool.isComponentsPatchEmpty())return false;
        if(!mouthEditable(player))return false;
        formingDie=true;if(!player.getAbilities().instabuild)tool.shrink(1);sync();return true;
    }
    private boolean mouthEditable(ServerPlayer player){
        if(!PressBedSeat.stagedAt(player.level(),worldPosition))return true;
        player.sendOverlayMessage(Component.translatable("status.veilmatics.press_bed.transfer.mouth_busy"));
        return false;
    }
    public Component status(){
        if(level instanceof ServerLevel server){
            var portal=portalStatus(server);if(portal!=null)return portal;
        }
        return Component.translatable("status.veilmatics.press_hall."+phase.name().toLowerCase(java.util.Locale.ROOT),work);
    }
    private @Nullable Component portalStatus(ServerLevel server){
        var key="status.veilmatics.portal_press.";
        boolean product=finished();
        if(portalOwner!=null&&portalCohort!=0&&
                TransportBlockEntity.present(server,portalOwner) instanceof PressHallCabinet cabinet){
            var run=cabinet.ownedPortal(worldPosition,portalCohort);
            if(run!=null&&!workpiece.isEmpty())return Component.translatable(key+
                    (product?"die_formed":"die_clamped"),workpiece.getCount(),workpiece.getHoverName(),run.readout(server));
        }
        // Don't assume an unattached legacy bed belongs to a portal. This is
        // an explicit probe, not an update to the mechanism or the client.
        if(!underCrosshead||phase==Phase.SHORT_STROKE)return null;
        var snap=VoxelPlant.read(server,worldPosition);
        if(!snap.formed()||PortalPressPlan.read(snap).bridges().stream().noneMatch(bridge->
                bridge.stations().stream().anyMatch(bay->bay.die().equals(worldPosition))))return null;
        if(product)return Component.translatable(key+"die_output",workpiece.getCount(),workpiece.getHoverName());
        if(phase==Phase.BLOCKED)return Component.translatable(key+"die_output_blocked");
        if(!workpiece.isEmpty())return Component.translatable(key+"die_ready",workpiece.getCount(),workpiece.getHoverName());
        var materials=ComponentUtils.formatList(job().lot(),item->item.getDefaultInstance().getHoverName());
        return Component.translatable(key+"die_empty",materials);
    }
    public @Nullable Direction shaftSide(){return shaft<0?null:Direction.from3DDataValue(shaft);}
    public int shaftMotion(){return turn;}
    public long shaftMoveTick(){return shaftTick;}
    void drive(PressHallPlan.Bay b,int teeth){
        int next=b.drive()==null?-1:b.drive().shaftFace().get3DDataValue();boolean changed=next!=shaft;
        if(changed){shaft=next;turn=0;}
        if(teeth>0){turn=CrankTravel.advance(turn,teeth,false);shaftTick=level==null?0:level.getGameTime();}
        else if(changed)sync();
    }
    boolean manualLoad(ServerPlayer who,ItemStack stack){
        if(formingDie||!workpiece.isEmpty()||!mouthEditable(who))return false;
        operation=PressDieWork.FLAT;workpiece=stack.copyWithCount(1);
        if(!who.getAbilities().instabuild)stack.shrink(1);
        phase(Phase.QUEUED);return true;
    }
    boolean take(ServerPlayer who){
        if(portalCohort!=0){
            var l=who.level();var core=portalOwner;
            if(core==null||!TransportBlockEntity.available(l,core))return false;
            if(TransportBlockEntity.present(l,core) instanceof PressHallCabinet cabinet&&
                    cabinet.portalOwns(worldPosition,portalCohort))return false;
            releasePortal(core,portalCohort);
        }
        if(motionPending()||phase==Phase.WORKING||portalCohort!=0)return false;
        if(workpiece.isEmpty()){
            if(!formingDie||!mouthEditable(who))return false;
            formingDie=false;give(who,FORMING_DIE_ITEM.get().getDefaultInstance());sync();return true;
        }
        var one=workpiece;var committed=heldParts;retire();
        give(who,one);for(var sat:committed)give(who,sat);
        phase(Phase.IDLE);return true;
    }
    private void give(ServerPlayer who,ItemStack part){
        if(!who.getInventory().add(part))Containers.dropItemStack(who.level(),worldPosition.getX()+.5,worldPosition.getY()+.5,worldPosition.getZ()+.5,part);
    }
    private void retire(){
        workpiece=ItemStack.EMPTY;heldParts=List.of();work=issuedFrom=span=0;
        travel=PressRamTravel.TICKS;moving=grid=shaftDrive=false;ram=owner=shaftPort=null;drivenFace=null;
        portalOwner=null;portalCohort=0;setChanged();
    }
    void phase(Phase requested){if(phase!=requested){phase=requested;sync();}}
    private void sync(){
        setChanged();
        if(level instanceof ServerLevel l){var s=getBlockState();clientAt=l.getGameTime();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}
    }
    private @Nullable ResourceHandler<ItemResource> endpoint(ServerLevel l,VoxelPlant.Snapshot snap,Direction face,boolean output){
        var p=snap.parts().get(worldPosition);var outer=worldPosition.relative(face);
        if(p==null||!p.exposed(face)||!TransportBlockEntity.available(l,outer))return null;
        var box=l.getCapability(Capabilities.Item.BLOCK,outer,face.getOpposite());
        return box!=null?box:BeltPortTransfer.at(l,outer,face.getOpposite(),output);
    }
    void load(ServerLevel l,VoxelPlant.Snapshot snap){
        var face=MachinePorts.resolve(l,worldPosition,getBlockState()).side(FEED);
        loadFrom(l,endpoint(l,snap,face,false));
    }
    boolean loadFrom(ServerLevel l,@Nullable ResourceHandler<ItemResource> source){
        if(source==null||!workpiece.isEmpty()||portalCohort!=0||isRemoved())return false;
        var recipe=job();var items=new ArrayList<ItemStack>();
        try(var tx=Transaction.openRoot()){
            for(var required:recipe.lot()){
                var raw=ItemResource.of(required);boolean found=false;
                for(int i=0;i<source.size();i++){
                    if(!source.getResource(i).equals(raw)||source.extract(i,raw,1,tx)!=1)continue;
                    items.add(required.getDefaultInstance());found=true;break;
                }
                if(!found)return false;
            }
            operation=recipe;workpiece=items.removeFirst();heldParts=List.copyOf(items);
            setChanged();tx.commit();if(!isRemoved())phase(Phase.QUEUED);return !isRemoved();
        }
    }
    boolean deliver(ServerLevel l,VoxelPlant.Snapshot snap,boolean really){
        var face=MachinePorts.resolve(l,worldPosition,getBlockState()).side(PRODUCT);
        return deliverTo(l,endpoint(l,snap,face,true),really);
    }
    boolean deliverTo(ServerLevel l,@Nullable ResourceHandler<ItemResource> dest,boolean really){
        if(dest==null||isRemoved()||really&&(!finished()||portalCohort!=0))return false;
        var product=really?ItemResource.of(workpiece):ItemResource.of(job().product());
        for(int i=0;i<dest.size();i++)try(var tx=Transaction.openRoot()){
            int amount=dest.insert(i,product,really?workpiece.getCount():1,tx);
            if(amount<=0)continue;
            if(really){
                workpiece.shrink(amount);boolean cleared=workpiece.isEmpty();
                if(cleared)retire();
                tx.commit();if(cleared)phase(Phase.IDLE);else sync();
            }return true;
        }return false;
    }
    /// One authoritative slot remains on this physical die. While a shared
    /// crosshead owns it, neither the legacy ram nor a manual take may settle it.
    void crosshead(boolean fitted,int lift){
        if(underCrosshead==fitted&&mounted==lift)return;
        underCrosshead=fitted;mounted=lift;
        if(fitted||lift==0)shaft=-1;
        sync();
    }

    boolean eligibleForPortal(){
        return !isRemoved()&&!workpiece.isEmpty()&&!finished()&&!motionPending()&&work==0&&portalCohort==0;
    }

    boolean bindPortal(BlockPos core,long cohort,PressDieWork planned){
        if(cohort<=0||!eligibleForPortal()||job()!=planned)return false;
        if(portalIdentity==0)portalIdentity=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);
        portalOwner=core.immutable();portalCohort=cohort;phase(Phase.QUEUED);setChanged();return true;
    }

    boolean matchesPortal(BlockPos core,long cohort,PressDieWork planned,boolean formed){
        return !isRemoved()&&portalCohort==cohort&&core.equals(portalOwner)
            &&!workpiece.isEmpty()&&finished()==formed&&operation==planned;
    }

    void releasePortal(BlockPos core,long cohort){
        if(portalCohort!=cohort||!core.equals(portalOwner))return;
        portalOwner=null;portalCohort=0;setChanged();phase(Phase.QUEUED);
    }

    /// Replaces the real blank at paid bottom, while the closed tool
    /// still owns the parcel. No handler or player can take it before top.
    void formPortal(BlockPos core,long cohort,PressDieWork planned){
        if(!matchesPortal(core,cohort,planned,false))return;
        workpiece=new ItemStack(operation.product(),operation.count());
        heldParts=List.of();
    }

    /// The cabinet publishes only after every owned die has been formed and
    /// the real workpiece ledger has been updated for that single contact.
    void syncPortalStock(){sync();}

    void finishPortal(BlockPos core,long cohort,PressDieWork planned){
        if(!matchesPortal(core,cohort,planned,true))return;
        portalOwner=null;portalCohort=0;phase=Phase.QUEUED;sync();
    }

    void pay(PressHallPlan.Bay b,BlockPos cabinet,boolean gridPaid,boolean shaftPaid,int paid){
        if(paid<=0||portalCohort!=0||underCrosshead||motionPending()||workpiece.isEmpty()||finished()||!matches(b))return;
        if(work==0){ram=b.ram();span=b.span();}
        owner=cabinet.immutable();grid=gridPaid;shaftDrive=shaftPaid;
        shaftPort=shaftPaid&&b.drive()!=null?b.drive().port():null;
        drivenFace=shaftPaid&&b.drive()!=null?b.drive().shaftFace():null;
        issuedFrom=work;work=Math.min(operation.workJ(span),work+paid);
        travel=0;moving=true;phase=Phase.WORKING;
        if(level instanceof ServerLevel l){advancedAt=l.getGameTime();wake(l,1);}
        sync();
    }

    /// An already bought interval lives on the real die. We freeze before
    /// entering an occupied local span and never rebill an accepted interval.
    void advance(ServerLevel l){
        if(!motionPending()||isRemoved()||advancedAt==l.getGameTime())return;
        advancedAt=l.getGameTime();
        Phase stopped=unsafe(l);
        if(stopped!=null){
            if(moving||phase!=stopped){moving=false;phase=stopped;sync();}
            wake(l,PressRamTravel.TICKS);return;
        }
        if(!moving){moving=true;phase=Phase.WORKING;sync();}
        travel++;setChanged();
        if(motionPending()){wake(l,1);return;}
        moving=grid=shaftDrive=false;shaftPort=null;drivenFace=null;
        if(work==operation.workJ(span)){
            workpiece=new ItemStack(operation.product(),operation.count());
            heldParts=List.of();phase=Phase.QUEUED;
        }
        sync();
    }

    private void wake(ServerLevel l,int delay){l.scheduleTick(worldPosition,getBlockState().getBlock(),delay);}
    @Override public void onLoad(){
        super.onLoad();
        if(motionPending()&&level instanceof ServerLevel l)wake(l,1);
    }

    private @Nullable Phase unsafe(ServerLevel l){
        if(owner==null||ram==null||!getBlockState().getValue(VoxelPlantBlock.FORMED))return Phase.OFFLINE;
        if(l.hasNeighborSignal(owner)||l.hasNeighborSignal(worldPosition))return Phase.STOPPED;
        var actual=VoxelPlant.read(l,worldPosition);
        if(!actual.formed()||!owner.equals(actual.core())||!actual.parts().containsKey(ram))return Phase.CHANGED;
        var control=actual.parts().get(owner);
        boolean physical=shaftDrive&&shaftPort!=null&&drivenFace!=null
            &&actual.parts().containsKey(shaftPort)&&MechanicalPressBlock.shopCoupled(l,shaftPort,drivenFace);
        if(!physical&&grid&&control!=null){
            var side=MachinePorts.resolve(l,owner,control.state()).side(POWER);
            physical=control.exposed(side)&&gridPath(l,owner,side);
        }
        if(!physical)return Phase.STARVED;

        float goal=operation.workJ(span);
        float start=PressRamTravel.work(issuedFrom,work,travel)/goal;
        float end=PressRamTravel.work(issuedFrom,work,travel+1)/goal;
        float low=PressRamTravel.bottom(span,start,end);
        float high=Math.max(PressRamTravel.height(span,start),PressRamTravel.height(span,end));
        int x=worldPosition.getX(),y=worldPosition.getY(),z=worldPosition.getZ();
        double base=y+Math.max(1,low), top=Math.min(y+span,y+high+4.2/16d);
        // Wide shoe, then the actual narrow telescoping rod. The bed and
        // cylinder are their intended endpoints, not treated as obstructions.
        var shoe=top>base?new AABB(x+3/16d,base,z+3/16d,x+13/16d,top,z+13/16d):null;
        var stem=new AABB(x+6/16d,base,z+6/16d,x+10/16d,y+span,z+10/16d);
        for(int dy=(int)Math.floor(base-y);dy<span;dy++)
            if(PowerCableBlock.loaded(l,worldPosition.above(dy))==null)return Phase.OFFLINE;
        return blocked(l,shoe)||blocked(l,stem)?Phase.OBSTRUCTION:null;
    }

    private static boolean gridPath(ServerLevel l,BlockPos owner,Direction face){
        var cache=GRID.computeIfAbsent(l,unused->new SupplyPaths());
        long tick=l.getGameTime();
        if(tick!=cache.tick){cache.tick=tick;cache.ready.clear();}
        return cache.ready.computeIfAbsent(new SupplyKey(owner,face),k->PowerCableBlock.connectedSupply(l,k.pos(),k.side()));
    }

    private static boolean blocked(ServerLevel l,@Nullable AABB box){
        if(box==null)return false;
        var shape=Shapes.create(box);
        for(var part:l.getBlockCollisions(null,box))
            if(Shapes.joinIsNotEmpty(part,shape,net.minecraft.world.phys.shapes.BooleanOp.AND))return true;
        return !l.getEntitiesOfClass(LivingEntity.class,box,mob->mob.isAlive()&&!mob.isSpectator()).isEmpty();
    }

    @Override public void preRemoveSideEffects(BlockPos p,BlockState state){
        if(level instanceof ServerLevel l){
            // This hook is for actual block replacement, not chunk unload.
            // No need to load a missing cabinet solely to report this loss.
            if(portalOwner!=null&&portalCohort>0&&
                    TransportBlockEntity.present(l,portalOwner) instanceof PressHallCabinet cabinet)
                cabinet.portalDieRemoved(worldPosition,portalCohort,l.getGameTime());
            for(var mat:heldParts)Containers.dropItemStack(l,p.getX()+.5,p.getY()+.5,p.getZ()+.5,mat);
            if(!workpiece.isEmpty())Containers.dropItemStack(l,p.getX()+.5,p.getY()+.5,p.getZ()+.5,workpiece);
            if(formingDie)Containers.dropItemStack(l,p.getX()+.5,p.getY()+.5,p.getZ()+.5,FORMING_DIE_ITEM.get().getDefaultInstance());
        }
        super.preRemoveSideEffects(p,state);
    }
    @Override protected void saveAdditional(ValueOutput n){
        super.saveAdditional(n);n.store("billet",ItemStack.OPTIONAL_CODEC,workpiece);n.putInt("work",work);n.putInt("span",span);
        if(ram!=null)n.putLong("ram",ram.asLong());
        n.putBoolean("forming_die",formingDie);n.putInt("operation",operation.ordinal());
        if(portalIdentity!=0)n.putLong("portal_bed_identity",portalIdentity);
        if(portalOwner!=null&&portalCohort>0){
            n.putLong("portal_press_owner",portalOwner.asLong());n.putLong("portal_press_cohort",portalCohort);
        }
        n.putInt("shaft_phase",turn);
        writeMotion(n);
        if(owner!=null)n.putLong("motion_owner",owner.asLong());
        if(shaftPort!=null)n.putLong("motion_shaft_pos",shaftPort.asLong());
        if(drivenFace!=null)n.putInt("motion_shaft_face",drivenFace.get3DDataValue());
        n.putBoolean("motion_grid",grid);n.putBoolean("motion_shaft",shaftDrive);
        n.store("held_components",ItemStack.OPTIONAL_CODEC.listOf(),heldParts);
    }
    @Override protected void loadAdditional(ValueInput n){
        super.loadAdditional(n);workpiece=n.read("billet",ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        operation=PressDieWork.saved(n.getIntOr("operation",0));formingDie=n.getBooleanOr("forming_die",false);
        portalOwner=n.getLong("portal_press_owner").map(BlockPos::of).orElse(null);
        portalCohort=portalOwner==null?0:Math.max(0,n.getLongOr("portal_press_cohort",0));
        portalIdentity=n.getLongOr("portal_bed_identity",portalIdentity);
        underCrosshead=n.getBooleanOr("portal_press_mounted",false);
        int locatorFace=n.getIntOr("portal_locator_feed",-1);
        visualFeed=locatorFace>=2&&locatorFace<6?Direction.from3DDataValue(locatorFace):null;
        visualLocator=visualFeed!=null&&n.getBooleanOr("portal_locator_up",false);
        visualMouths=underCrosshead?n.getIntOr("portal_preview_mouths",-1):-1;
        heldParts=n.read("held_components",ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
        int visible=n.getIntOr("visible_stock",-1);
        if(visible>=0)workpiece=switch(visible){case 1->Items.IRON_INGOT.getDefaultInstance();case 2->IRON_PLATE.get().getDefaultInstance();
            case 3->PLANT_FRAME_ITEM.get().getDefaultInstance();case 4->new ItemStack(HALL_PRESS_BEAM_ITEM.get(),Math.clamp(n.getIntOr("visible_count",1),1,2));default->ItemStack.EMPTY;};
        work=n.getIntOr("work",0);mounted=n.getIntOr("height",0);span=n.getIntOr("span",0);ram=n.getLong("ram").map(BlockPos::of).orElse(null);
        issuedFrom=Math.clamp(n.getIntOr("motion_from",work),0,Math.max(0,work));
        travel=Math.clamp(n.getIntOr("motion_elapsed",PressRamTravel.TICKS),0,PressRamTravel.TICKS);
        moving=visible>=0&&motionPending()&&n.getBooleanOr("motion_running",false);
        owner=n.getLong("motion_owner").map(BlockPos::of).orElse(null);
        shaftPort=n.getLong("motion_shaft_pos").map(BlockPos::of).orElse(null);
        int face=n.getIntOr("motion_shaft_face",-1);drivenFace=face<0?null:Direction.from3DDataValue(face);
        grid=n.getBooleanOr("motion_grid",false);shaftDrive=n.getBooleanOr("motion_shaft",false);
        shaft=n.getIntOr("shaft_side",-1);turn=n.getIntOr("shaft_phase",0);shaftTick=n.getLongOr("shaft_tick",0);
        clientAt=n.getLongOr("seen",0);phase=Phase.values()[Math.clamp(n.getIntOr("phase",Phase.OFFLINE.ordinal()),0,Phase.values().length-1)];
    }
    private void writeMotion(ValueOutput n){
        n.putInt("motion_from",issuedFrom);n.putInt("motion_elapsed",travel);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider reg){
        var n=new CompoundTag();n.putInt("work",work);n.putInt("span",span);n.putInt("phase",phase.ordinal());n.putLong("seen",clientAt);
        n.putInt("visible_stock",stockKind());n.putInt("visible_count",visibleCount());n.putInt("height",mounted);n.putInt("operation",operation.ordinal());
        n.putInt("motion_from",issuedFrom);n.putInt("motion_elapsed",travel);n.putBoolean("motion_running",moving);
        n.putBoolean("forming_die",formingDie);n.putInt("shaft_side",shaft);n.putInt("shaft_phase",turn);n.putLong("shaft_tick",shaftTick);
        n.putBoolean("portal_press_mounted",underCrosshead);
        if(underCrosshead&&level instanceof ServerLevel server){
            var ports=MachinePorts.resolve(server,worldPosition,getBlockState());
            var feed=ports.side(FEED);
            n.putInt("portal_preview_mouths",PressBedRoute.Die.packMouths(feed,ports.side(PRODUCT)));
            if(feed.getAxis().isHorizontal()){
                n.putInt("portal_locator_feed",feed.get3DDataValue());
                // A finished part is still clamped during the paid rise.
                // Lower the stop before the first real transfer at safe top.
                n.putBoolean("portal_locator_up",!workpiece.isEmpty()&&(!finished()||portalCohort!=0));
            }
        }
        return n;
    }
}
