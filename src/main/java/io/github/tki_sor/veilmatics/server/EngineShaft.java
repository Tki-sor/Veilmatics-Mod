package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// All cylinders share a single shaft and a single steam account. More cylinders
/// change attainable torque and work per interval; none creates extra joules.
public final class EngineShaft extends EnergyBuffer{
    EngineBanks.Layout works=EngineBanks.NONE;
    private VoxelPlant.@Nullable Snapshot structure;
    private List<Map.Entry<BlockPos,Direction>> chests=List.of();
    private boolean opening,dirty=true;
    private int drawn,nextChest,receiptSize,nextWater;
    int pumpCredit;long pumped;
    private long paid,window=Long.MIN_VALUE,receipt=Long.MIN_VALUE;
    private int[] scene=new int[0];
    private @Nullable AABB bounds;
    EngineShaft(BlockPos p,BlockState s){super(p,s);}
    int stored(){return Math.clamp(joules(),0,Expansion.EXPANDED_J-1);}
    static @Nullable EngineShaft core(ServerLevel l,VoxelPlant.Snapshot s){
        var c=s.core();return s.formed()&&c!=null&&TransportBlockEntity.present(l,c) instanceof EngineShaft e?e:null;
    }
    void bind(ServerLevel l,VoxelPlant.Snapshot s){
        if(s==structure)return;structure=s;works=s.formed()?EngineBanks.read(s):EngineBanks.NONE;
        var list=new ArrayList<>(works.intakes().entrySet());list.sort(Comparator.comparingLong(e->e.getKey().asLong()));chests=List.copyOf(list);
        var a=EngineBanks.pose(works,worldPosition);if(!Arrays.equals(scene,a)){scene=a;dirty=true;bounds=null;broadcast(l);}
    }
    static Drive turn(ServerLevel l,BlockPos outlet,Direction toward,int teeth,DriveIntent intent){
        if(!PowerCableBlock.activePosition(l,outlet))return Drive.UNLOADED;
        var g=VoxelPlant.read(l,outlet);var e=core(l,g);if(e==null)return Drive.CRANK_AXIS;e.bind(l,g);
        var st=l.getBlockState(outlet);
        if(!EngineHouseBlock.Fitting.output(st)||st.getValue(EngineHouseBlock.Fitting.FACE)!=toward||!e.works.shafts().contains(outlet))return Drive.CRANK_AXIS;
        return e.work(l,teeth,intent,outlet);
    }
    private Drive work(ServerLevel l,int teeth,DriveIntent intent,BlockPos outlet){
        if(teeth<1||teeth>works.teeth()||opening)return Drive.CRANK_STANDBY;
        if(SignalLanes.held(l,worldPosition)||SignalLanes.held(l,outlet))return Drive.MOTOR_PAUSED;
        long now=l.getGameTime(),interval=now/10;int used=interval==window?drawn:0;
        if(used+teeth>works.perWindow())return Drive.CRANK_STANDBY;
        int reserve=stored(),cost=teeth*CrankTravel.TOOTH_J;
        boolean run=intent==DriveIntent.RUN||intent==DriveIntent.RUN_STORED;
        var admission=SteamMain.Admission.NONE;var topology=structure;
        opening=true;
        try{
            if(reserve<cost){
                if(intent==DriveIntent.RUN_STORED||intent==DriveIntent.LOCAL)return Drive.CRANK_STANDBY;
                for(int i=0;i<chests.size();i++){
                    int slot=Math.floorMod(nextChest+i,chests.size());var p=chests.get(slot);
                    if(SignalLanes.held(l,p.getKey()))continue;
                    var feed=SteamMain.select(l,p.getKey(),p.getValue());var offer=feed.stroke(l,false);
                    if(offer.joules+reserve<cost)continue;
                    admission=run?feed.stroke(l,true):offer;
                    if(admission.joules>0){if(run)nextChest=(slot+1)%chests.size();break;}
                }
                if(admission.joules+reserve<cost)return Drive.CRANK_DRY;
            }
            if(run){
                // A redstone callback in the supply network can remove the engine.
                // Revalidate before delivering shaft work; loss through a broken valve is a vent, never a second credit.
                if(isRemoved()||TransportBlockEntity.present(l,worldPosition)!=this||VoxelPlant.read(l,outlet)!=topology)return Drive.UNLOADED;
                store(reserve+admission.joules-cost);window=interval;drawn=used+teeth;
                receiptSize=receipt==now?receiptSize+teeth:teeth;receipt=now;paid=Math.min(Long.MAX_VALUE-teeth,paid)+teeth;
                if(admission==SteamMain.Admission.WET){int remaining=Expansion.FEED_MB;
                    for(var p:works.exhausts().entrySet()){remaining-=CondenserBody.collect(l,p.getKey(),remaining,p.getValue());if(remaining<=0)break;}}
                setChanged();broadcast(l);
            }
            return Drive.CRANK_READY;
        }finally{opening=false;}
    }
    private record WaterStroke(FluidLine feed,FluidLine drain,int volume,int price){}
    private static @Nullable WaterStroke stroke(ServerLevel l,BlockPos p,BlockState state,int span){
        if(!(state.getBlock() instanceof EnginePumpBlock)||!state.getValue(VoxelPlantBlock.FORMED))return null;
        var out=EnginePumpBlock.discharge(state);var in=out.getOpposite();
        var feed=FluidLine.intake(l,p.relative(in),out);var drain=FluidLine.makeup(l,p.relative(out),in);
        if(feed.exhausted()||drain.exhausted()||feed.hot()||drain.hot()||!feed.hasReserveWater()||feed.available()==0||drain.room()==0||feed.sharesCircuit(drain))return null;
        int vol=Math.min(Math.min(feed.available(),drain.room()),Math.min(500,span*100));int base=feed.relayPrice(drain,p,vol);
        int head=drain.receivingHead16(p,null,vol,false);if(base<=0||head==Integer.MAX_VALUE)return null;
        return new WaterStroke(feed,drain,vol,Math.max(base,2+Math.max(0,head-16*p.getY())/64));
    }
    boolean pump(ServerLevel l){
        if(opening||!works.ready()||SignalLanes.held(l,worldPosition)
                ||net.neoforged.neoforge.transfer.transaction.Transaction.getLifecycle()!=net.neoforged.neoforge.transfer.transaction.Transaction.Lifecycle.NONE)return false;
        var rods=works.waterEnds();if(rods.isEmpty())return false;
        int start=Math.floorMod(nextWater,rods.size()),visits=Math.min(4,rods.size());boolean flowing=false;var g=structure;
        for(int n=0;n<visits;n++){
            var rod=rods.get((start+n)%rods.size());var p=rod.crank().relative(rod.bank(),rod.span());
            if(!PowerCableBlock.activePosition(l,p)||SignalLanes.held(l,p))continue;
            var state=l.getBlockState(p);var s=stroke(l,p,state,rod.span());if(s==null)continue;
            int teeth=Math.min(works.teeth(),Math.max(0,works.perWindow()-(window==l.getGameTime()/10?drawn:0)));
            int unit=CrankTravel.TOOTH_J,amount=Math.min(s.volume(),(pumpCredit+teeth*unit)/s.price());
            if(amount<=0)continue;int due=Math.ceilDiv(Math.max(0,amount*s.price()-pumpCredit),unit);
            if(due>0){if(!work(l,due,DriveIntent.RUN,worldPosition).running())continue;pumpCredit+=due*unit;setChanged();}
            if(isRemoved()||g!=VoxelPlant.read(l,p)||l.getBlockState(p)!=state)break;
            var actual=stroke(l,p,state,rod.span());if(actual==null)continue;
            int moved=actual.feed.passTo(actual.drain,Math.min(amount,pumpCredit/actual.price));
            if(moved>0){pumpCredit-=moved*actual.price;pumped=Math.min(pumped,Long.MAX_VALUE-moved)+moved;flowing=true;setChanged();}
        }
        nextWater=(start+visits)%rods.size();return flowing;
    }
    public int[] scene(){return scene;}
    public double turns(long now,float partial){double pending=receipt==Long.MIN_VALUE?0:receiptSize*(1.-Math.clamp((now-receipt+partial)/8.,0.,1.));return(Math.floorMod(paid,1_048_576L)-pending)/16.;}
    public AABB extent(){if(bounds!=null)return bounds;var b=new AABB(worldPosition);for(int i=0;i+5<scene.length;i+=6){var p=worldPosition.offset(scene[i],scene[i+1],scene[i+2]);b=b.minmax(new AABB(p)).minmax(new AABB(p.relative(Direction.from3DDataValue(scene[i+3]),scene[i+4])));}return bounds=b;}
    long usedTeeth(){return paid;}
    private void broadcast(ServerLevel l){if(!isRemoved()){var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putLong("stroke_work",paid);o.putLong("stroke_window",window);o.putInt("stroke_drawn",drawn);o.putInt("steam_chest",nextChest);o.putInt("pump_work",pumpCredit);o.putLong("lifted_water",pumped);o.putInt("pump_order",nextWater);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);paid=Math.max(0,i.getLongOr("stroke_work",0));window=i.getLongOr("stroke_window",Long.MIN_VALUE);drawn=Math.max(0,i.getIntOr("stroke_drawn",0));pumpCredit=Math.clamp(i.getIntOr("pump_work",0),0,5000);pumped=Math.max(0,i.getLongOr("lifted_water",0));nextWater=Math.max(0,i.getIntOr("pump_order",0));nextChest=Math.max(0,i.getIntOr("steam_chest",0));digest(i);}
    private void digest(ValueInput i){paid=Math.max(0,i.getLongOr("stroke_work",paid));receipt=i.getLongOr("stroke_tick",Long.MIN_VALUE);receiptSize=Math.max(0,i.getIntOr("pulse",0));i.getIntArray("cylinders").ifPresent(a->{if(a.length%6==0&&a.length<=6*VoxelPlant.PART_LIMIT){scene=a;bounds=null;}});}
    private CompoundTag snapshot(boolean shape){var n=new CompoundTag();n.putLong("stroke_work",paid);n.putLong("stroke_tick",receipt);n.putInt("pulse",receiptSize);if(shape)n.putIntArray("cylinders",scene);return n;}
    @Override public void onDataPacket(net.minecraft.network.Connection c,ValueInput in){digest(in);}
    @Override public void handleUpdateTag(ValueInput in){digest(in);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){return snapshot(true);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this,(e,r)->{boolean shape=dirty;dirty=false;return snapshot(shape);});}
}
