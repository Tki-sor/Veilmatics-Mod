package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.Containers;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

/// The cabinet syncs one effective silhouette on a structural edit; there is
/// no block entity or network update on each post, beam or decorative gusset.
public final class PressHallCabinet extends BlockEntity {
    private int[] body=new int[0];
    private final LinkedHashMap<BlockPos,PortalPressRun> portals=new LinkedHashMap<>();
    private List<PressPortalSketch.Shape> portalShell=List.of();
    private List<PressPortalSketch.Motion> portalMovement=List.of(),lastPressSample=List.of();
    private int[] portalShapePacket=new int[0];
    private @org.jspecify.annotations.Nullable PortalPressPlan lastPortalLayout;
    private boolean shapeAwaitingSend,portalFast;
    public List<PressPortalSketch.Shape> portalShell(){return portalShell;}
    public List<PressPortalSketch.Motion> portalMovement(){return portalMovement;}
    @org.jspecify.annotations.Nullable PortalPressRun portal(BlockPos anchor){return portals.get(anchor);}
    boolean portalOwns(BlockPos bed,long token){return ownedPortal(bed,token)!=null;}
    @org.jspecify.annotations.Nullable PortalPressRun ownedPortal(BlockPos bed,long token){
        for(var run:portals.values())if(run.owns(bed,token))return run;
        return null;
    }

    /// Only a live die's removal can report that it has released its actual
    /// stock. Neither a missing client model nor an unloaded chunk can do so.
    void portalDieRemoved(BlockPos die,long token,long now){
        for(var run:portals.values())if(run.recordDieRemoval(die,token,now)){
            setChanged();return;
        }
    }

    /// Quote-time guard only. A proposed shape never represents a production run.
    @org.jspecify.annotations.Nullable BlockPos paidRebuildConflict(PortalPressPlan proposed){
        for(var entry:portals.entrySet()){
            var link=entry.getKey();
            var bridge=proposed.bridges().stream().filter(b->b.link().equals(link)).findFirst().orElse(null);
            var blocked=entry.getValue().rebuildConflict(link,bridge);
            if(blocked!=null)return blocked;
        }
        return null;
    }
    boolean activePortal(){return portalFast;}

    boolean clearMouth(ServerLevel level,PortalPressPlan layout,BlockPos die){
        for(var b:layout.bridges())if(b.stations().stream().anyMatch(d->d.die().equals(die))){
            var run=portals.get(b.link());
            return run!=null&&!run.working()&&run.structureActive(level,b);
        }
        return false;
    }
    boolean hasPortals(){return !portals.isEmpty();}
    @org.jspecify.annotations.Nullable Component portalRepairReadout(ServerLevel level){
        for(var run:portals.values())if(run.repairReadout(level)!=null)return run.readout(level);
        return null;
    }
    void pressPortals(ServerLevel l,VoxelPlant.Snapshot body,PortalPressPlan plan,
                      PressCrossbarDrive.@org.jspecify.annotations.Nullable Grid grid,PortalPressRun.Material transfer){
        var retained=new HashSet<BlockPos>();var viewed=new ArrayList<PressPortalSketch.Motion>();
        portalFast=false;
        for(var bridge:plan.bridges()){
            retained.add(bridge.link());
            var run=portals.computeIfAbsent(bridge.link(),at->new PortalPressRun());
            run.tick(l,worldPosition,body,bridge,grid,transfer);
            if(isRemoved())return;
            viewed.add(run.motion(bridge));portalFast|=run.urgent();
        }
        for(var entry:portals.entrySet()){
            if(!retained.contains(entry.getKey()))entry.getValue().unseated(l.getGameTime());
            if(entry.getValue().dirty())setChanged();
        }
        var n=portals.size();portals.entrySet().removeIf(e->!retained.contains(e.getKey())&&!e.getValue().seenWork());
        if(portals.size()!=n)setChanged();
        if(plan!=lastPortalLayout){
            lastPortalLayout=plan;
            var packed=small(PressPortalSketch.steel(plan));
            if(!Arrays.equals(portalShapePacket,packed)){portalShapePacket=packed;shapeAwaitingSend=true;}
        }
        syncPortal(l,viewed);
    }
    void retractPortals(ServerLevel l){
        portalFast=false;lastPortalLayout=null;
        for(var run:portals.values())run.unseated(l.getGameTime());
        if(portalShapePacket.length!=0){portalShapePacket=new int[0];shapeAwaitingSend=true;}
        syncPortal(l,List.of());
        setChanged();
    }
    private void syncPortal(ServerLevel l,List<PressPortalSketch.Motion> viewed){
        boolean regenerate=shapeAwaitingSend||viewed.size()!=lastPressSample.size();
        if(!regenerate)for(int i=0;i<viewed.size();i++)
            if(viewed.get(i).changedComparedTo(lastPressSample.get(i))){regenerate=true;break;}
        if(regenerate){lastPressSample=List.copyOf(viewed);sync(l);}
    }
    private List<PressHullSketch.Cell> visual=List.of();
    private final LinkedHashMap<BlockPos,PressLiftCarriage> lifts=new LinkedHashMap<>();
    private long[] liftSteel=new long[0],liftMotion=new long[0];
    private @org.jspecify.annotations.Nullable PressTowerLiftPlan lastLiftPlan;
    private record Ledger(long lift,long translate,long delivered,boolean held){}
    private List<Ledger> lastLiftPay=List.of();
    private int[] oldBodyView=new int[0],oldLiftView=new int[0],oldCarView=new int[0];
    private PressLiftSketch.Steel viewPlan=PressLiftSketch.steel(new long[0]);
    private List<PressLiftCarriage.Picture> viewMotion=List.of();
    public PressLiftSketch.Steel liftVisual(){return viewPlan;}
    public List<PressLiftCarriage.Picture> liftMotion(){return viewMotion;}
    public List<PressLiftCarriage> lifts(){return List.copyOf(lifts.values());}
    boolean hasLifts(){return !lifts.isEmpty();}
    boolean activeLift(){return lifts.values().stream().anyMatch(PressLiftCarriage::activeClock);}
    public void retractLifts(ServerLevel level){
        if(liftSteel.length==0&&liftMotion.length==0)return;
        for(var carrier:lifts.values())carrier.holdDetached();
        liftSteel=liftMotion=new long[0];lastLiftPlan=null;sync(level);
    }
    void deliveries(ServerLevel level,PressTowerLiftPlan plan,boolean enabled){
        var known=new HashSet<PressLiftCarriage>();var pictured=new ArrayList<PressLiftCarriage.Picture>();
        for(var flight:plan.flights()){
            var carrier=lifts.get(flight.base());
            if(carrier==null)for(var existing:lifts.values())if(flight.holds(existing.seat())){carrier=existing;break;}
            if(carrier==null){carrier=new PressLiftCarriage(flight.base());lifts.put(flight.base(),carrier);}
            known.add(carrier);
            carrier.handle(level,flight,plan.clearance(),enabled&&!level.hasNeighborSignal(flight.head()));
            pictured.add(carrier.picture(flight));
        }
        // A detached non-empty cabin remains recoverable. Empty old accounts
        // do not grow indefinitely when a factory reuses its control cabinet.
        lifts.values().removeIf(c->{
            if(known.contains(c))return false;
            c.holdDetached();return !c.occupied();
        });
        var next=PressLiftSketch.vehicles(pictured);
        var metal=plan==lastLiftPlan?liftSteel:PressLiftSketch.steel(plan);
        lastLiftPlan=plan;
        if(!Arrays.equals(metal,liftSteel)||!Arrays.equals(next,liftMotion)){
            liftMotion=next;liftSteel=metal;sync(level);setChanged();
        }
        var report=lifts.values().stream().map(c->new Ledger(c.liftJ(),c.transferJ(),c.dropCount(),c.occupied())).toList();
        if(!report.equals(lastLiftPay)){lastLiftPay=report;setChanged();}
    }
    private void sync(ServerLevel level){
        var block=getBlockState();level.sendBlockUpdated(worldPosition,block,block,Block.UPDATE_CLIENTS);
    }
    public PressHallCabinet(BlockPos p,BlockState s){super(ContentRegistry.HALL_PRESS_CABINET_ENTITY.get(),p,s);}
    void rebuild(ServerLevel l,VoxelPlant.Snapshot s){
        int[] fresh=PressHullSketch.encode(worldPosition,s);
        if(Arrays.equals(body,fresh))return;
        body=fresh;sync(l);
    }
    public List<PressHullSketch.Cell> visual(){return visual;}
    @Override protected void loadAdditional(ValueInput input){
        super.loadAdditional(input);
        int[] formed=input.getIntArray("formed_steel").orElseGet(()->new int[0]);
        if(!Arrays.equals(oldBodyView,formed)){oldBodyView=formed;visual=PressHullSketch.decode(formed);}
        int[] steel=input.getIntArray("lift_steel").orElseGet(()->new int[0]);
        if(!Arrays.equals(oldLiftView,steel)){oldLiftView=steel;viewPlan=PressLiftSketch.steel(wide(steel));}
        int[] travel=input.getIntArray("lift_motion").orElseGet(()->new int[0]);
        if(!Arrays.equals(oldCarView,travel)){oldCarView=travel;viewMotion=PressLiftSketch.vehicles(wide(travel));}
        input.getIntArray("portal_visual_metal").ifPresent(p->portalShell=PressPortalSketch.steel(wide(p)));
        input.getIntArray("portal_visual_motion").ifPresent(p->portalMovement=PressPortalSketch.motion(wide(p)));
        int portalsLoaded=input.getIntOr("portal_common_count",-1);
        if(portalsLoaded>=0){
            portals.clear();
            for(int i=0;i<Math.min(portalsLoaded,VoxelPlant.PART_LIMIT);i++)
                input.child("portal_common_"+i).ifPresent(entry->
                    portals.putIfAbsent(BlockPos.of(entry.getLongOr("portal_common_link",0)),PortalPressRun.load(entry)));
        }
        int loaded=input.getIntOr("press_carriages",-1);
        if(loaded>=0){
            lifts.clear();for(int i=0;i<Math.min(loaded,VoxelPlant.PART_LIMIT);i++)
                input.child("carriage_"+i).map(PressLiftCarriage::load).ifPresent(c->lifts.putIfAbsent(c.seat(),c));
        }
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider reg){return viewTag(true);}
    private CompoundTag viewTag(boolean fullPortal){
        var n=new CompoundTag();n.putIntArray("formed_steel",body);
        n.putIntArray("lift_steel",small(liftSteel));n.putIntArray("lift_motion",small(liftMotion));
        if(fullPortal)n.putIntArray("portal_visual_metal",portalShapePacket);
        if(fullPortal||!lastPressSample.isEmpty())n.putIntArray("portal_visual_motion",small(PressPortalSketch.motion(lastPressSample)));
        return n;
    }
    private static int[] small(long[] source){
        int[] packed=new int[source.length*2];
        for(int i=0;i<source.length;i++){packed[2*i]=(int)(source[i]>>>32);packed[2*i+1]=(int)source[i];}
        return packed;
    }
    private static long[] wide(int[] input){
        if(input.length%2!=0||input.length>VoxelPlant.PART_LIMIT*32)return new long[0];
        var result=new long[input.length/2];
        for(int i=0;i<result.length;i++)result[i]=(long)input[2*i]<<32|(input[2*i+1]&0xffffffffL);
        return result;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);int i=0;
        out.putInt("portal_common_count",portals.size());
        for(var row:portals.entrySet()){
            var entry=out.child("portal_common_"+i++);entry.putLong("portal_common_link",row.getKey().asLong());row.getValue().save(entry);
        }
        i=0;out.putInt("press_carriages",lifts.size());
        for(var car:lifts.values())car.save(out.child("carriage_"+i++));
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState state){
        if(level instanceof ServerLevel l)for(var car:lifts.values()){
            var one=car.recover();
            if(!one.isEmpty())Containers.dropItemStack(l,p.getX()+.5,p.getY()+.5,p.getZ()+.5,one);
        }
        super.preRemoveSideEffects(p,state);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){
        boolean include=shapeAwaitingSend;shapeAwaitingSend=false;
        return ClientboundBlockEntityDataPacket.create(this,(be,registries)->viewTag(include));
    }
}
