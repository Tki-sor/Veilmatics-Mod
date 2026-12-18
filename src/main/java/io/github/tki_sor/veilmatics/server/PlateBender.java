package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// One electric drive pays for the width actually being rolled. Stores for the
/// incoming sheet and the final shells are real adjacent inventories.
public final class PlateBender extends EnergyBuffer {
    private VoxelPlant.@Nullable Snapshot body;
    private PlateRollGeometry.Layout layout;
    private boolean forming,changedShape=true;
    private int storedWork,lastSheets;
    private long paid,receipt=Long.MIN_VALUE,operated=Long.MIN_VALUE,products;
    private int travel,lastTurn,sheetShape;
    private int[] rails=new int[0];
    private @Nullable AABB bounds;
    PlateBender(BlockPos p,BlockState s){super(p,s);}
    void bind(ServerLevel l,VoxelPlant.Snapshot g){
        if(g==body)return;body=g;layout=PlateRollGeometry.read(g);var geometry=g.formed()?PlateRollGeometry.motion(layout,worldPosition):new int[0];
        if(!Arrays.equals(geometry,rails)){rails=geometry;changedShape=true;bounds=null;broadcast(l);}
    }
    private record Job(ElectricWorkshopBlock.Batch slots,int sheets,int mode){}
    private static @Nullable Job reserve(ServerLevel l,Container a,BlockPos p,Container b,BlockPos q,Item item,int n,int mode){
        var batch=new ElectricWorkshopBlock.Batch(l);
        if(mode==2){
            if(!batch.sharedReserve(a,p,STEEL_PLATE.get(),-4*n)||!batch.sharedReserve(a,p,IRON_PLATE.get(),-2*n)||!batch.sharedReserve(a,p,SHAFT_ITEM.get(),-n))return null;
        }else if(mode==1){
            if(!batch.sharedReserve(a,p,IRON_PLATE.get(),-n)||!batch.sharedReserve(a,p,COPPER_STRIP.get(),-2*n))return null;
        }else if(!batch.sharedReserve(a,p,STEEL_PLATE.get(),-n))return null;
        return batch.sharedReserve(b,q,item,mode==2?4*n:n)?new Job(batch,n,mode):null;
    }
    private int lastMode;
    private @Nullable Job next(ServerLevel l,PlateRollGeometry.Die d){
        // A feed-shared mill can still run its plain lanes beside shaped stock.
        // A rail assembly is one coupled batch, not two independent single-channel recipes.
        for(int step=1;step<=3;step++){int mode=(lastMode+step)%3;int capacity=mode==2?d.trackPairs():mode==1?d.channels():d.plain();
            if(capacity<=0)continue;Item out=mode==2?WAREHOUSE_TRACK_ITEM.get():mode==1?WASH_FLUME_ITEM.get():d.sleeve()?ROLLED_STEEL_SLEEVE.get():CURVED_STEEL_PANEL.get();
            for(var f:layout.feeds()){var p=f.store();var a=MechanicalPressBlock.inventory(l,p);if(a==null)continue;
                int stock=mode==2?Math.min(a.countItem(SHAFT_ITEM.get()),Math.min(a.countItem(STEEL_PLATE.get())/4,a.countItem(IRON_PLATE.get())/2)):mode==1?Math.min(a.countItem(IRON_PLATE.get()),a.countItem(COPPER_STRIP.get())/2):a.countItem(STEEL_PLATE.get());
                int cap=Math.min(capacity,stock);
                if(cap<1)continue;
                for(var port:layout.exits()){var q=port.store();var b=MechanicalPressBlock.inventory(l,q);if(b==null)continue;
                    var j=reserve(l,a,p,b,q,out,cap,mode);if(j!=null)return j;
                    int hi=cap-1,lo=1;Job fits=null;while(lo<=hi){int n=(lo+hi)>>>1;j=reserve(l,a,p,b,q,out,n,mode);if(j==null)hi=n-1;else{fits=j;lo=n+1;}}
                    if(fits!=null)return fits;
                }
            }
        }return null;
    }
    boolean cycle(ServerLevel l){
        if(forming||isRemoved()||l.getGameTime()==operated||SignalLanes.held(l,worldPosition))return false;
        var g=VoxelPlant.read(l,worldPosition);bind(l,g);if(!g.formed()||!layout.ready())return false;
        var d=layout.die();var j=next(l,d);if(j==null)return false;
        int cost=j.sheets*(j.mode==2?4800:j.mode==1?1800:d.price()),rating=Math.min(4000,400*j.sheets*(j.mode==2?2:1)),request=Math.min(rating,Math.max(0,cost-storedWork));
        var before=j.slots.snapshot();forming=true;
        try{
            operated=l.getGameTime();int drawn=request==0?0:PowerCableBlock.transfer(l,worldPosition,null,request,rating,true);
            if(isRemoved()||TransportBlockEntity.present(l,worldPosition)!=this)return false;
            if(drawn>0){storedWork+=drawn;paid+=drawn;lastTurn=Math.max(1,Math.min(25,25*drawn/rating));travel=(travel+lastTurn)&4095;receipt=l.getGameTime();
                sheetShape=j.mode==2?4:j.mode==1?3:d.sleeve()?2:1;lastSheets=j.sheets*(j.mode==2?2:1);setChanged();broadcast(l);}
            if(storedWork<cost||SignalLanes.held(l,worldPosition)||VoxelPlant.read(l,worldPosition)!=g||!j.slots.matches(before))return false;
            // The input/output identity matters even if a callback replaced the
            // complete crate with another crate containing identical stacks.
            var live=next(l,d);if(live==null||live.sheets!=j.sheets||live.mode!=j.mode)return false;
            storedWork-=cost;lastMode=live.mode;products+=live.sheets*(live.mode==2?4:1);setChanged();live.slots.release();return true;
        }finally{forming=false;}
    }
    public int[] pose(){return rails;}
    public int profile(){return sheetShape;}
    public int sheets(){return lastSheets;}
    public double phase(long now,float partial){double age=receipt==Long.MIN_VALUE?20:Math.clamp(now-receipt+partial,0.,10.);
        return (travel-lastTurn*(1.-age/10.))/100.;}
    public double forming(long now,float partial){return receipt==Long.MIN_VALUE?0:Math.clamp(1.-(now-receipt+partial)/11.,0.,1.);}
    public AABB extent(){if(bounds!=null)return bounds;var b=new AABB(worldPosition);
        for(int i=0;i+7<rails.length;i+=8){var p=worldPosition.offset(rails[i],rails[i+1],rails[i+2]);b=b.minmax(new AABB(p)).minmax(new AABB(p.relative(Direction.from3DDataValue(rails[i+3]),rails[i+4]-1)));}return bounds=b.inflate(.5);}
    long work(){return paid;}
    long count(){return products;}
    private void broadcast(ServerLevel l){if(!isRemoved()){var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("roll_work",storedWork);o.putInt("last_profile",lastMode);o.putLong("sheet_work",paid);o.putLong("rolled",products);o.putInt("roll_angle",travel);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);lastMode=Math.clamp(i.getIntOr("last_profile",i.getBooleanOr("last_channel",false)?1:0),0,2);storedWork=Math.clamp(i.getIntOr("roll_work",0),0,VoxelPlant.PART_LIMIT*4800);
        paid=Math.max(0,i.getLongOr("sheet_work",0));products=Math.max(0,i.getLongOr("rolled",0));digest(i);}
    private void digest(ValueInput i){travel=i.getIntOr("roll_angle",travel)&4095;receipt=i.getLongOr("work_tick",receipt);
        lastTurn=Math.clamp(i.getIntOr("speed",lastTurn),0,25);lastSheets=Math.clamp(i.getIntOr("sheets",lastSheets),0,VoxelPlant.PART_LIMIT);
        sheetShape=Math.clamp(i.getIntOr("shape",sheetShape),0,4);i.getIntArray("rolls").ifPresent(a->{if(a.length%8==0&&a.length<=8*VoxelPlant.PART_LIMIT){rails=a;bounds=null;}});}
    private CompoundTag sync(boolean shape){var n=new CompoundTag();n.putInt("roll_angle",travel);n.putLong("work_tick",receipt);n.putInt("speed",lastTurn);n.putInt("sheets",lastSheets);n.putInt("shape",sheetShape);if(shape)n.putIntArray("rolls",rails);return n;}
    @Override public void onDataPacket(net.minecraft.network.Connection c,ValueInput in){digest(in);}
    @Override public void handleUpdateTag(ValueInput in){digest(in);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){return sync(true);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this,(e,r)->{boolean s=changedShape;changedShape=false;return sync(s);});}
}
