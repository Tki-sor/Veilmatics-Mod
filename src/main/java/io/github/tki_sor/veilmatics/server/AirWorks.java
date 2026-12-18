package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.PneumaticBlock.*;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Potential work is stored in the actual receiver cells, not in a bounding box. Every
/// new bottle must be exchanged for an empty physical shell, with delivery space reserved.
public final class AirWorks extends EnergyBuffer{
    public static final int VESSEL=6000, BOTTLE=2000, STROKE=150, DELIVERY=250;
    private int gas,press,stations,available=-1,stationCapacity;
    int cellCapacity;
    VoxelPlant.@Nullable Snapshot surveyed;
    private PressureVessel.@Nullable Meter volumeMeter;
    private long lastMotion=Long.MIN_VALUE,window=Long.MIN_VALUE;
    private int windowWork,portCursor,pendingBottle;
    private long gateAt;
    private boolean moving,needsBalance;
    private long nextBalance;
    private VoxelPlant.@Nullable Snapshot shape;
    private java.util.Map<BlockPos,Integer> reserves=java.util.Map.of();
    int floor(BlockPos terminal){return capacity()/4*reserves.getOrDefault(terminal,0);}
    private List<BlockPos> tanks=List.of(),tasks=List.of();
    public AirWorks(BlockPos p,BlockState state){super(p,state);cellCapacity=state.getBlock() instanceof Receiver?VESSEL:0;}
    int gas(){return gas;}
    public long lastMotion(){return lastMotion;}
    int capacity(){return stationCapacity;}
    int compressors(){return press;}
    int motors(){return stations;}
    static @Nullable AirWorks at(ServerLevel l,BlockPos p){return TransportBlockEntity.present(l,p) instanceof AirWorks b?b:null;}
    static @Nullable AirWorks hub(ServerLevel l,VoxelPlant.Snapshot g){
        if(!g.formed()||!FAMILY.equals(g.family())||g.core()==null)return null;
        var h=at(l,g.core());if(h!=null)h.bind(l,g);return h;
    }
    void bind(ServerLevel l,VoxelPlant.Snapshot g){
        if(g==shape)return;shape=g;press=stations=0;available=-1;
        List<BlockPos> all=new ArrayList<>(),active=new ArrayList<>();var valveMap=new java.util.HashMap<BlockPos,Integer>();
        volumeMeter=null;
        if(PressureVessel.reliable(g)&&g.count("vessel_manway")>0)volumeMeter=new PressureVessel.Meter(l,g,PressureVessel.plan(g));
        if(g.formed())for(var part:g.parts().values()){
            var s=part.state();var b=s.getBlock();
            if(b instanceof AirPriorityValve){
                var face=s.getValue(AirPriorityValve.FACE);var pos=part.pos().relative(face);var served=g.parts().get(pos);
                if(served!=null&&!part.exposed(face)&&!served.exposed(face.getOpposite())&&AirPriorityValve.serves(served.state()))
                    valveMap.merge(pos,s.getValue(AirPriorityValve.RESERVE),Math::max);
                continue;
            }
            if(b instanceof Receiver||b instanceof PressureVessel.Manway){all.add(part.pos());continue;}
            if(b instanceof Port port&&part.exposed(s.getValue(Port.FACING))){
                if(port.intake){press++;active.add(part.pos());}else stations++;
            }else if(b instanceof Dock&&part.exposed(s.getValue(Dock.FACING))&&part.exposed(Direction.UP))active.add(part.pos());
        }
        reserves=java.util.Map.copyOf(valveMap);
        all.sort(Comparator.naturalOrder());active.sort(Comparator.naturalOrder());tanks=List.copyOf(all);tasks=List.copyOf(active);
        recount(l);portCursor=0; needsBalance=g.formed()&&all.size()>1;nextBalance=0;
    }
    private void recount(ServerLevel l){int cap=0;for(var pos:tanks){var tank=at(l,pos);if(tank!=null)cap+=tank.cellCapacity;}stationCapacity=cap;available=-1;}
    void configure(ServerLevel l,int cap,int value){boolean changed=cellCapacity!=cap;cellCapacity=cap;setGas(l,value,changed);}
    int total(ServerLevel l){
        if(available>=0)return available;
        int value=0;boolean complete=true;
        for(var p:tanks){var t=at(l,p);if(t!=null)value+=t.gas;else complete=false;}
        if(complete)available=value;
        return value;
    }
    private void setGas(ServerLevel l,int value){
        setGas(l,value,false);
    }
    private void setGas(ServerLevel l,int value,boolean resize){
        if(value==gas&&!resize)return;gas=value;setChanged();var state=getBlockState();if(!state.hasProperty(Receiver.BAND))return;
        int band=cellCapacity<=0||gas==0?0:(int)Math.min(4,Math.ceilDiv((long)gas*4,cellCapacity));
        if(state.getValue(Receiver.BAND)!=band)l.setBlock(worldPosition,state.setValue(Receiver.BAND,band),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
    }
    /// Preflight all touched physical vessels, then mutate only the preflighted set. A
    /// disconnected volume never shrinks or silently moves its stored air to another pod.
    private boolean exchange(ServerLevel l,int delta){
        var cells=new ArrayList<AirWorks>();int remaining=Math.abs(delta);
        for(var p:tanks){var t=at(l,p);if(t==null)return false;
            int portion=Math.min(remaining,delta>0?t.cellCapacity-t.gas:t.gas);
            if(portion>0){remaining-=portion;cells.add(t);}if(remaining==0)break;}
        if(remaining!=0)return false;
        remaining=Math.abs(delta);
        for(var t:cells){int take=Math.min(remaining,delta>0?t.cellCapacity-t.gas:t.gas);t.setGas(l,t.gas+(delta>0?take:-take));remaining-=take;}
        if(available>=0)available+=delta;
        needsBalance=tanks.size()>1;
        return true;
    }
    /// A working header equalizes connected vessels at most once a second, not once
    /// per load. It only acts after a real connection or transfer. Until it does, each
    /// local gauge and a disconnected vessel retain their actual, possibly unequal fill.
    private void settle(ServerLevel l){
        if(!needsBalance||l.getGameTime()<nextBalance||tanks.size()<2)return;
        var live=new AirWorks[tanks.size()];int total=0;
        for(int i=0;i<live.length;i++){
            var cell=at(l,tanks.get(i));if(cell==null)return;
            total+=cell.gas;live[i]=cell;
        }
        if(stationCapacity==0)return;
        int prefix=0,prior=0;
        for(var cell:live){prefix+=cell.cellCapacity;int cumulative=(int)Math.ceilDiv((long)prefix*total,stationCapacity);
            cell.setGas(l,cumulative-prior);prior=cumulative;}
        available=total;needsBalance=false;nextBalance=l.getGameTime()+20;
    }
    void cycle(ServerLevel l){
        if(moving)return;
        if(volumeMeter!=null&&volumeMeter.resample(l)){recount(l);needsBalance=true;}
        settle(l);
        if(tasks.isEmpty()||SignalLanes.held(l,worldPosition))return;
        moving=true;
        try{
            var batch=tasks;var original=shape;int limit=Math.min(8,batch.size());
            for(int i=0;i<limit&&tasks==batch&&shape==original;i++){
                var place=tasks.get(portCursor);portCursor=(portCursor+1)%tasks.size();
                var unit=at(l,place);if(unit==null||SignalLanes.held(l,place))continue;var state=unit.getBlockState();
                if(state.getBlock() instanceof Port port&&port.intake){
                    int room=capacity()-total(l);var face=state.getValue(Port.FACING);
                    for(int teeth=Math.min(3,room/STROKE);teeth>0;teeth--){
                        if(!MechanicalPressBlock.gearFeed(l,place,face,teeth,MechanicalPressBlock.DriveIntent.PREVIEW).running())continue;
                        var admitted=shape;
                        if(MechanicalPressBlock.gearFeed(l,place,face,teeth,MechanicalPressBlock.DriveIntent.RUN).running()
                             &&at(l,place)==unit&&VoxelPlant.read(l,place)==admitted&&shape==admitted&&exchange(l,teeth*STROKE))unit.pulse(l);
                        break;
                    }
                }else if(state.getBlock() instanceof Dock) bottle(l,place,state);
            }
        }finally{moving=false;}
    }
    private static @Nullable Container inventory(ServerLevel l,BlockPos p){
        return TransportBlockEntity.available(l,p)?TransportBlockEntity.storage(l,TransportBlockEntity.present(l,p)):null;
    }
    private void bottle(ServerLevel l,BlockPos p,BlockState dock){
        var gate=at(l,p);if(gate==null)return;
        var bin=inventory(l,p.relative(dock.getValue(Dock.FACING)));if(bin==null)return;
        if(gate.pendingBottle!=0){
            if(l.getGameTime()<gate.gateAt)return;
            var receipt=new ItemStack(gate.pendingBottle==2?ContentRegistry.COMPRESSED_AIR_FLASK.get():ContentRegistry.EMPTY_CANISTER.get());
            int destination=free(bin,receipt);if(destination<0)return;
            var stack=bin.getItem(destination);if(stack.isEmpty())bin.setItem(destination,receipt);else stack.grow(1);
            bin.setChanged();gate.setBottle(l,0);return;
        }
        boolean release=dock.getValue(Dock.DECANT);int delta=release?BOTTLE:-BOTTLE;
        int stored=total(l);if(release?capacity()-stored<BOTTLE:stored-BOTTLE<floor(p))return;
        var input=inventory(l,p.above());if(input==null)return;
        var standard=new ItemStack(release?ContentRegistry.COMPRESSED_AIR_FLASK.get():ContentRegistry.EMPTY_CANISTER.get());
        var outgoing=new ItemStack(release?ContentRegistry.EMPTY_CANISTER.get():ContentRegistry.COMPRESSED_AIR_FLASK.get());
        if(free(bin,outgoing)<0)return;
        for(int i=0;i<input.getContainerSize();i++){
            var held=input.getItem(i);
            if(held.isEmpty()||!ItemStack.isSameItemSameComponents(held,standard))continue;
            if(!exchange(l,delta))return;
            input.removeItem(i,1);input.setChanged();gate.gateAt=l.getGameTime()+8;gate.setBottle(l,release?1:2);return;
        }
    }
    private static int free(Container bin,ItemStack filled){
        for(int j=0;j<bin.getContainerSize();j++){
            var dest=bin.getItem(j);
            if(bin.canPlaceItem(j,filled)&&(dest.isEmpty()||ItemStack.isSameItemSameComponents(dest,filled)&&dest.getCount()<bin.getMaxStackSize(dest)))return j;
        }
        return -1;
    }
    private void setBottle(ServerLevel l,int cargo){
        pendingBottle=cargo;setChanged();var s=getBlockState();
        if(s.getBlock() instanceof Dock&&s.getValue(Dock.CARGO)!=cargo)
            l.setBlock(worldPosition,s.setValue(Dock.CARGO,cargo),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(pendingBottle!=0&&level instanceof ServerLevel server){
            var real=new ItemStack(pendingBottle==2?ContentRegistry.COMPRESSED_AIR_FLASK.get():ContentRegistry.EMPTY_CANISTER.get());
            pendingBottle=0; Block.popResource(server,p,real);
        }
        super.preRemoveSideEffects(p,s);
    }
    static MechanicalPressBlock.Drive turn(ServerLevel l,BlockPos p,Direction toward,int teeth,MechanicalPressBlock.DriveIntent intent){
        var s=PowerCableBlock.loaded(l,p);
        if(s==null||!Port.outlet(s)||s.getValue(Port.FACING)!=toward)return MechanicalPressBlock.Drive.CRANK_AXIS;
        var shape=VoxelPlant.read(l,p);var hub=hub(l,shape);var unit=at(l,p);
        if(hub==null||unit==null||hub.moving||SignalLanes.held(l,p)||SignalLanes.held(l,hub.worldPosition))return MechanicalPressBlock.Drive.CRANK_STANDBY;
        int nowWork=unit.window==l.getGameTime()/10?unit.windowWork:0;
        if(teeth<1||teeth>5||nowWork+teeth>5)return MechanicalPressBlock.Drive.CRANK_STANDBY;
        int gas=hub.total(l),rating=(long)gas*4<hub.capacity()?2:(long)gas*2<hub.capacity()?3:5;
        if(teeth>rating||gas-teeth*DELIVERY<hub.floor(p))return MechanicalPressBlock.Drive.CRANK_STANDBY;
        if(intent==MechanicalPressBlock.DriveIntent.RUN||intent==MechanicalPressBlock.DriveIntent.RUN_STORED){
            hub.moving=true;
            try{
                if(!hub.exchange(l,-teeth*DELIVERY))return MechanicalPressBlock.Drive.CRANK_STANDBY;
                unit.window=l.getGameTime()/10;unit.windowWork=nowWork+teeth;unit.pulse(l);
            }finally{hub.moving=false;}
        }
        return MechanicalPressBlock.Drive.CRANK_READY;
    }
    private void pulse(ServerLevel l){
        long last=lastMotion;lastMotion=l.getGameTime();setChanged();if(last!=lastMotion){var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}
    }
    @Override protected void saveAdditional(ValueOutput out){super.saveAdditional(out);if(gas!=0)out.putInt("air_work",gas);
        if(pendingBottle!=0){out.putInt("bottle_seat",pendingBottle);out.putLong("valve_due",gateAt);}
        if(window!=Long.MIN_VALUE){out.putLong("air_window",window);out.putInt("air_used",windowWork);}}
    @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);gas=Math.clamp(in.getIntOr("air_work",0),0,getBlockState().getBlock() instanceof PressureVessel.Manway?PressureVessel.MAX:VESSEL);
        pendingBottle=Math.clamp(in.getIntOr("bottle_seat",0),0,2);gateAt=in.getLongOr("valve_due",0);
        window=in.getLongOr("air_window",Long.MIN_VALUE);windowWork=Math.clamp(in.getIntOr("air_used",0),0,5);shape=null;}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider p){var n=new CompoundTag();n.putLong("air_motion",lastMotion);return n;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public void handleUpdateTag(ValueInput i){lastMotion=i.getLongOr("air_motion",Long.MIN_VALUE);}
    @Override public void onDataPacket(net.minecraft.network.Connection c,ValueInput i){handleUpdateTag(i);}
}
