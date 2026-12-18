package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// The mark on the wall is not a timer. The moving deck's level is exactly the
/// liquid taken through the upper sluice and not yet returned to the tailrace.
public final class CanalLockEntity extends BlockEntity {
    static final int FLOW=250,PERIOD=5;
    int water; private ItemStack load=ItemStack.EMPTY; private boolean lowering;
    private boolean pinned,collectBack;private @Nullable BlockPos returnDock;private Direction returnFace=Direction.NORTH;private long route;private int paidArea,paidRise;
    private boolean servicing; private LockCourses.@Nullable Face serviceDrain,serviceDock;
    private String why="layout";private VoxelPlant.Snapshot surveyed;private LockCourses.Run layout;
    private int[] floor=new int[0];private int baseY;private long wake,bankCheck;private boolean tight;private int previousWater;private long lastMotion;
    public CanalLockEntity(BlockPos p,BlockState s){super(ContentRegistry.CANAL_LIFT_BODY.get(),p,s);}
    public int[] floor(){return floor;}public int base(){return baseY;}public int water(){return water;}
    public int width(){return paidArea;}public int rise(){return paidRise;}public int previousWater(){return previousWater;}public long motionTime(){return lastMotion;}
    public ItemStack cargo(){return load;}
    Component status(){String key="status.veilmatics.canal_lift."+why;if(why.equals("weighing"))return Component.translatable(key,load.getCount(),Math.min(load.getMaxStackSize(),paidArea*LockCourses.PARCELS));return why.equals("rising")||why.equals("lowering")||why.startsWith("side_")?Component.translatable(key,water,paidArea*paidRise*LockCourses.MB,load.getCount()):Component.translatable(key);}
    private static @Nullable ResourceHandler<ItemResource> items(ServerLevel l,LockCourses.Face end,boolean output){
        var outside=end.outside();if(!l.isLoaded(outside))return null;
        var h=BeltPortTransfer.at(l,outside,end.out().getOpposite(),output);
        return h!=null?h:l.getCapability(Capabilities.Item.BLOCK,outside,end.out().getOpposite());
    }
    private static int moveWater(ServerLevel l,LockCourses.Face port,int max,boolean draw,boolean commit){
        var q=port.outside();if(max<=0||!l.isLoaded(q))return 0;
        var h=l.getCapability(Capabilities.Fluid.BLOCK,q,port.out().getOpposite());if(h==null)return 0;
        int n=0;var water=FluidResource.of(Fluids.WATER);try(var tx=Transaction.openRoot()){
            for(int i=0;i<h.size()&&n<max;i++)n+=draw?h.extract(i,water,max-n,tx):h.insert(i,water,max-n,tx);
            if(n>0&&commit)tx.commit();
        }return n;
    }
    private boolean waiting(ServerLevel l,LockCourses.Face end){
        var h=items(l,end,false);if(h==null)return false;
        for(int i=0;i<h.size();i++)if(!h.getResource(i).isEmpty()&&h.getAmountAsLong(i)>0)return true;
        return false;
    }
    /// When a real second material reaches the boarding contact it must not
    /// deadlock a mixed belt behind a short lot. Read-only transfer proves
    /// that the next parcel is really available; no item is reserved early.
    private boolean anotherLot(ServerLevel l,LockCourses.Face landing){
        var h=items(l,landing,false);if(h==null||load.isEmpty())return false;
        var same=ItemResource.of(load);boolean next=false;
        for(int i=0;i<h.size();i++){var offered=h.getResource(i);if(offered.isEmpty()||h.getAmountAsLong(i)<=0)continue;
            try(var tx=Transaction.openRoot()){
                if(h.extract(i,offered,1,tx)==0)continue;
                if(offered.equals(same))return false;
                next=true;
            }
        }return next;
    }
    private boolean pickup(ServerLevel l,LockCourses.Run run){
        if(!take(l,run,run.lower()))return false;
        serviceDrain=run.drain();serviceDock=run.lower();pinned=true;route=run.signature();lowering=false;collectBack=false;returnDock=null;update(l);return true;
    }
    private boolean take(ServerLevel l,LockCourses.Run run,LockCourses.Face gate){
        var h=items(l,gate,false);if(h==null)return false;
        for(int i=0;i<h.size();i++){var good=h.getResource(i);if(good.isEmpty())continue;
            if(!load.isEmpty()&&!good.equals(ItemResource.of(load)))continue;
            int max=Math.min(good.toStack(1).getMaxStackSize(),run.floor().size()*LockCourses.PARCELS)-load.getCount();
            if(max<=0)return false;
            try(var tx=Transaction.openRoot()){int n=h.extract(i,good,max,tx);if(n<=0)continue;
                var physical=good.toStack(n);tx.commit();if(load.isEmpty())load=physical;else load.grow(n);
                return true;}
        }return false;
    }
    private boolean unload(ServerLevel l,LockCourses.Run run){
        if(!deliver(l,run.upper()))return false;
        if(load.isEmpty()){lowering=true;collectBack=true;}update(l);return true;
    }
    private boolean deliver(ServerLevel l,LockCourses.Face dest){
        var h=items(l,dest,true);if(h==null)return false;var good=ItemResource.of(load);int n=0;
        try(var tx=Transaction.openRoot()){for(int i=0;i<h.size()&&n<load.getCount();i++)n+=h.insert(i,good,load.getCount()-n,tx);
            if(n<=0)return false;tx.commit();}
        load.shrink(n);if(load.isEmpty())load=ItemStack.EMPTY;return true;
    }
    private void weigh(ServerLevel l,@Nullable BlockPos p,int n){
        if(p==null)return;var s=PowerCableBlock.loaded(l,p);
        if(s!=null&&s.getBlock() instanceof CanalLift.Scale&&s.getValue(CanalLift.Scale.LOAD)!=n){
            l.setBlock(p,s.setValue(CanalLift.Scale.LOAD,n),Block.UPDATE_CLIENTS);l.updateNeighbourForOutputSignal(p,s.getBlock());
        }
    }
    private void berth(ServerLevel l,LockCourses.@Nullable Face at,int mark){
        if(at==null)return;
        var p=at.block();var s=PowerCableBlock.loaded(l,p);
        if(s!=null&&s.getBlock() instanceof CanalLift.Landing&&s.getValue(CanalLift.BERTH)!=mark)
            l.setBlock(p,s.setValue(CanalLift.BERTH,mark),Block.UPDATE_CLIENTS);
    }
    // The counterweight sits centered until water really passes the corresponding
    // outside fitting. A stalled branch neither flickers nor polls the neighbor.
    private @Nullable BlockPos workingGate;private long gateUntil;
    private void gate(ServerLevel l,BlockPos pos,int value){var b=PowerCableBlock.loaded(l,pos);
        if(b!=null&&b.getBlock() instanceof CanalLift.Sluice&&b.getValue(CanalLift.Sluice.BALANCE)!=value)
            l.setBlock(pos,b.setValue(CanalLift.Sluice.BALANCE,value),Block.UPDATE_CLIENTS);}
    private void floor(ServerLevel l,LockCourses.Run r){
        paidArea=r.floor().size();paidRise=r.rise();baseY=r.lower().block().getY()-worldPosition.getY();floor=new int[paidArea*2];int j=0;
        for(var p:r.floor()){floor[j++]=p.getX()-worldPosition.getX();floor[j++]=p.getZ()-worldPosition.getZ();}update(l);
    }
    /// An ordinary click is still a readout. Only a halted or damaged paid lift can be recovered.
    boolean requestService(ServerLevel l){
        if(!pinned)return false;
        var r=LockCourses.find(VoxelPlant.read(l,worldPosition));
        if(r!=null&&r.signature()==route){
            if(!l.hasNeighborSignal(worldPosition))return false;
            serviceDrain=r.drain();serviceDock=r.lower();
        }
        if(serviceDrain==null||serviceDock==null)return false;
        servicing=true;collectBack=false;wake=0;why="service_drain";update(l);return true;
    }
    private boolean originalPresent(ServerLevel l,LockCourses.@Nullable Face f,boolean sluice){
        if(f==null)return false;
        var s=PowerCableBlock.loaded(l,f.block());return s!=null&&(sluice?s.getBlock() instanceof CanalLift.Sluice:s.getBlock() instanceof CanalLift.Landing)&&s.getValue(CanalLift.FACING)==f.out();
    }
    private boolean recoveryClear(ServerLevel l,int lo,int hi){
        if(paidArea<=0||floor.length!=paidArea*2)return false;
        for(int i=0;i<floor.length;i+=2)for(int y=lo;y<=hi;y++){
            var cell=PowerCableBlock.loaded(l,worldPosition.offset(floor[i],baseY+y,floor[i+1]));if(cell==null||!cell.isAir())return false;
        }return true;
    }
    private void service(ServerLevel l,long now){
        if(water>0){
            int a=LockCourses.MB*Math.max(1,paidArea),target=Math.max(0,water-FLOW*paidArea);
            if(!recoveryClear(l,target/a,Math.ceilDiv(water,a))){why="service_obstruction";return;}
            if(!originalPresent(l,serviceDrain,true)){why="service_drain";return;}
            int n=moveWater(l,serviceDrain,water-target,false,true);if(n==0){why="service_drain";return;}
            previousWater=water;water-=n;lastMotion=now;why="service_lowering";update(l);return;
        }
        if(!load.isEmpty()){
            if(!originalPresent(l,serviceDock,false)||!deliver(l,serviceDock)){why="service_dock";return;}
            update(l);if(!load.isEmpty())return;
        }
        pinned=servicing=lowering=collectBack=false;returnDock=null;serviceDrain=serviceDock=null;route=0;
        why="service_done";update(l);
    }
    void step(ServerLevel l){
        long now=l.getGameTime();if(now<wake)return;wake=now+PERIOD;
        if(workingGate!=null&&now>=gateUntil){gate(l,workingGate,1);workingGate=null;}
        var shape=VoxelPlant.read(l,worldPosition);if(surveyed!=shape){var old=layout;surveyed=shape;layout=LockCourses.find(shape);
            bankCheck=0;workingGate=null;
            if(old!=null)for(var middle:old.balancing())gate(l,middle.block(),0);
            if(layout!=null)for(var middle:layout.balancing())gate(l,middle.block(),1);
            if(old!=null){berth(l,old.lower(),0);berth(l,old.upper(),0);weigh(l,old.weighbridge(),0);berth(l,old.backLow(),0);berth(l,old.backHigh(),0);}
            if(layout!=null&&(!pinned||route==layout.signature()))floor(l,layout);
            else if(!pinned&&floor.length>0){floor=new int[0];paidArea=paidRise=0;update(l);}
        }
        if(servicing){service(l,now);return;}
        var r=layout;if(r==null||pinned&&route!=r.signature()){why=pinned?"restore":"layout";wake=now+20;return;}
        if(pinned&&serviceDrain==null){serviceDrain=r.drain();serviceDock=r.lower();setChanged();}
        boolean bottom=water==0,top=water==r.full();
        berth(l,r.lower(),bottom?(!lowering&&!load.isEmpty()?2:1):0);berth(l,r.upper(),top?(!lowering&&!load.isEmpty()?2:1):0);
        berth(l,r.backHigh(),top?(lowering&&!load.isEmpty()?2:1):0);berth(l,r.backLow(),bottom?(lowering&&!load.isEmpty()?2:1):0);
        if(r.weighbridge()!=null){int max=Math.min(load.isEmpty()?64:load.getMaxStackSize(),paidArea*LockCourses.PARCELS);
            weigh(l,r.weighbridge(),bottom&&!lowering&&!load.isEmpty()?Math.clamp(Math.ceilDiv(4*load.getCount(),max),1,4):0);}
        if(l.hasNeighborSignal(worldPosition)){why="paused";return;}
        if(!pinned){
            if(!waiting(l,r.lower())){why="empty";wake=now+20;return;}
            if(!r.clear(l,0,r.rise())){why="blocked";return;}
            for(int i=0;i<r.rise();i++)if(!r.sealed(l,i)){why="bank";return;}
            if(moveWater(l,r.intake(),1,true,false)==0 && LockSidePonds.exchange(l,r.balancing(),r.lower().block().getY(),r.floor().size(),0,1,true,false).mb()==0){why="dry";wake=now+15;return;}
            if(!pickup(l,r)){why="empty";return;}
        }
        // Weigh many actual belt arrivals into the same parcel. Only an empty
        // float can begin a new lot; two differently tagged stacks never combine.
        if(bottom&&!lowering&&!load.isEmpty()&&r.weighbridge()!=null){
            int limit=Math.min(load.getMaxStackSize(),r.floor().size()*LockCourses.PARCELS);
            if(load.getCount()<limit)pickup(l,r);
            if(load.getCount()<limit&&!l.hasNeighborSignal(r.weighbridge())&&!anotherLot(l,r.lower())){why="weighing";return;}
        }
        // The return berth is a second physical inventory contact. Never pull
        // the just-delivered goods back out of the forward receiving chest.
        if(collectBack&&lowering&&top){
            collectBack=false;
            if(r.backHigh()!=null&&r.backLow()!=null&&take(l,r,r.backHigh())){
                returnDock=r.backLow().block();returnFace=r.backLow().out();
            }
            update(l);
        }
        if(lowering&&bottom&&!load.isEmpty()){
            var dest=r.backLow();
            if(dest==null||!dest.block().equals(returnDock)||dest.out()!=returnFace){why="return_path";return;}
            if(deliver(l,dest)){why="unload_back";update(l);}else why="full_back";return;
        }
        int area=LockCourses.MB*r.floor().size();
        int y=Math.min(r.rise(),water/area),next=lowering?Math.max(0,y-1):Math.min(r.rise(),y+1);
        if(!r.clear(l,Math.min(y,next),Math.max(y,next))){why="blocked";return;}
        if(!lowering&&y<r.rise()){
            if(now>=bankCheck){
                tight=true;for(int tier=0;tier<=y;tier++)if(!r.sealed(l,tier)){tight=false;break;}
                bankCheck=now+20;
            }
            if(!tight||!r.sealed(l,y)){why="bank";return;}
        }
        if(!lowering&&water==r.full()){why=unload(l,r)?"unload":"full";return;}
        if(lowering&&load.isEmpty()&&water==0){pinned=false;collectBack=false;returnDock=null;route=0;why="empty";update(l);return;}
        int limit=Math.min(FLOW*paidArea,lowering?water:r.full()-water);
        var side=LockSidePonds.exchange(l,r.balancing(),r.lower().block().getY(),paidArea,water,limit,!lowering,true);
        if(side.mb()>0){var at=r.balancing().get(side.port()).block();if(workingGate!=null&&!workingGate.equals(at))gate(l,workingGate,1);
            workingGate=at;gateUntil=now+PERIOD+1;gate(l,at,lowering?3:2);}
        int n=side.mb()>0?side.mb():moveWater(l,lowering?r.drain():r.intake(),limit,!lowering,true);
        if(n==0){why=lowering?"drain":"dry";return;}
        previousWater=water;water+=lowering?-n:n;lastMotion=now;why=side.mb()>0?(lowering?"side_out":"side_in"):(lowering?"lowering":"rising");update(l);
    }
    private void update(ServerLevel l){setChanged();l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);}
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l){var stack=load;load=ItemStack.EMPTY;if(!stack.isEmpty())Block.popResource(l,p,stack);}
        super.preRemoveSideEffects(p,s);
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);
        o.putInt("lift_mb",water);o.putBoolean("lowering",lowering);o.putBoolean("pinned",pinned);o.putBoolean("collect_back",collectBack);
        o.putBoolean("servicing",servicing);writeFace(o,"service_drain",serviceDrain);writeFace(o,"service_dock",serviceDock);
        if(returnDock!=null){o.putLong("return_dock",returnDock.asLong());o.putInt("return_face",returnFace.get3DDataValue());}o.putLong("route",route);
        o.putInt("area",paidArea);o.putInt("rise",paidRise);o.putInt("base_y",baseY);o.putIntArray("deck",floor);
        o.store("freight",ItemStack.OPTIONAL_CODEC,load);o.putInt("prev",previousWater);o.putLong("moved",lastMotion);
    }
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);
        paidArea=Math.clamp(i.getIntOr("area",0),0,LockCourses.MAX_WIDTH);paidRise=Math.clamp(i.getIntOr("rise",0),0,LockCourses.LIMIT);
        water=Math.clamp(i.getIntOr("lift_mb",0),0,paidArea*paidRise*LockCourses.MB);lowering=i.getBooleanOr("lowering",false);pinned=i.getBooleanOr("pinned",false);
        servicing=pinned&&i.getBooleanOr("servicing",false);serviceDrain=readFace(i,"service_drain");serviceDock=readFace(i,"service_dock");
        collectBack=i.getBooleanOr("collect_back",false);returnDock=i.getLong("return_dock").map(BlockPos::of).orElse(null);returnFace=Direction.from3DDataValue(i.getIntOr("return_face",2));
        route=i.getLongOr("route",0);baseY=i.getIntOr("base_y",0);var f=i.getIntArray("deck").orElseGet(()->new int[0]);floor=f.length==paidArea*2?f:new int[0];
        load=i.read("freight",ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);previousWater=i.getIntOr("prev",water);lastMotion=i.getLongOr("moved",0);
    }
    private static void writeFace(ValueOutput o,String k,LockCourses.@Nullable Face f){if(f!=null){o.putLong(k,f.block().asLong());o.putInt(k+"_side",f.out().get3DDataValue());}}
    private static LockCourses.@Nullable Face readFace(ValueInput i,String k){return i.getLong(k).map(v->new LockCourses.Face(BlockPos.of(v),Direction.from3DDataValue(i.getIntOr(k+"_side",2)))).orElse(null);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider regs){return saveCustomOnly(regs);}
}
