package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// Liquid, immersed stock and paid hoist work all survive a save. Re-forming
/// the frame is not a source of water, and a stopped hoist never delivers a part.
public final class QuenchBath extends EnergyBuffer{
    QuenchFloor.@Nullable Layout layout;
    VoxelPlant.@Nullable Snapshot shape;
    final ForgeTongs.Travel tongs=new ForgeTongs.Travel();
    private ForgeTongs.@Nullable Track track;
    private boolean cartShown;private long previousCart,clientCart,glideCart,warmCart;private int loadCart;
    public boolean carriage(){return cartShown;}
    public int carried(long now){return now<=warmCart?loadCart:-loadCart;}
    private double cartAxis(boolean x,long now,float pt){double t=Math.clamp((now-glideCart+pt)/4.,0,1);var a=BlockPos.of(previousCart);var b=BlockPos.of(clientCart);return x?a.getX()+(b.getX()-a.getX())*t:a.getZ()+(b.getZ()-a.getZ())*t;}
    public double cartX(long now,float pt){return cartAxis(true,now,pt);}
    public double cartZ(long now,float pt){return cartAxis(false,now,pt);}
    private int water,stock,bound,hold,work,needed,seatDy;
    private boolean cooled,look,busy;
    private long used,lifted,lastStep=Long.MIN_VALUE,nextFill=Long.MIN_VALUE;
    private int[] skin=new int[0];
    private int showLevel,showStock,showPose;
    private float clientFrom; private long clientLiftTime;
    private @Nullable AABB box;
    QuenchBath(BlockPos p,BlockState s){super(p,s);}
    static int dose(int k){return k==2?1000:250;}
    static Item raw(int k){return k==2?FORGED_RING.get():STEPPED_SHAFT.get();}
    static Item finished(int k){return k==2?HARDENED_RACE.get():HARDENED_MANDREL.get();}
    long spentWater(){return used;}long spentWork(){return lifted;}int liquid(){return water+bound;}int id(){return stock;}
    boolean active(){return stock!=0||tongs.moving();} boolean activeStock(){return stock!=0;}
    public int[] floor(){return skin;}
    public int levelBand(){return showLevel;}public int shown(){return showStock;}public float hoist(long now,float partial,boolean reduced){if(reduced)return showPose;return net.minecraft.util.Mth.lerp(Math.clamp((now-clientLiftTime+partial)/5f,0f,1f),clientFrom,showPose);}
    public AABB extent(){if(box!=null)return box;var b=new AABB(worldPosition);for(int i=2;i+2<skin.length;i+=3)b=b.minmax(new AABB(worldPosition.offset(skin[i],-skin[0],skin[i+1])));if(cartShown){b=b.minmax(new AABB(worldPosition.offset(BlockPos.of(clientCart))));b=b.minmax(new AABB(worldPosition.offset(BlockPos.of(previousCart))));}return box=b.inflate(.3);}
    void bind(ServerLevel l,VoxelPlant.Snapshot s){
        if(s==shape)return;shape=s;layout=s.formed()?QuenchFloor.read(s):null;
        var a=layout;track=a==null?null:ForgeTongs.Track.build(s,a);int[] k=a==null?new int[0]:a.geometry();
        if(a!=null){
            // A smaller trough has a real overflow lip: only standing, unreserved water spills.
            int kept=Math.max(0,a.capacity()-bound);if(water>kept){water=kept;setChanged();}
        }
        if(!Arrays.equals(k,skin)){skin=k;box=null;look=true;publish(l);}else cartChanged(l);
    }
    record Intake(QuenchBath bath,QuenchFloor.Layout floor){}
    static @Nullable Intake station(ServerLevel l,BlockPos p,Direction facing){
        var s=PowerCableBlock.loaded(l,p);if(s==null||!s.is(QUENCH_APRON.get())||s.getValue(QuenchParts.Face.FACING)!=facing)return null;
        var plant=VoxelPlant.read(l,p);if(!plant.formed()||plant.core()==null||!(TransportBlockEntity.present(l,plant.core()) instanceof QuenchBath b))return null;
        b.bind(l,plant);var f=b.layout;return f!=null&&f.aprons().get(p)==facing?new Intake(b,f):null;
    }
    /// Called only by the immediately adjacent hot anvil, not an inventory.
    static boolean offer(ServerLevel l,BlockPos at,Direction face,int k,long warmUntil,@Nullable Runnable remove){
        var state=PowerCableBlock.loaded(l,at);
        if(state!=null&&state.is(FORGE_PICKUP.get())&&state.getValue(QuenchParts.Face.FACING)==face){
            var s=VoxelPlant.read(l,at);if(!s.formed()||s.core()==null||!(TransportBlockEntity.present(l,s.core()) instanceof QuenchBath b)||b.busy)return false;
            b.bind(l,s);return b.layout!=null&&b.track!=null&&b.tongs.ask(l,b,b.track,b.layout,at,k,warmUntil,remove);
        }
        var i=station(l,at,face);if(i==null||i.bath.busy||i.bath.tongs.moving())return false;
        if(remove!=null&&warmUntil<l.getGameTime())return i.bath.coldReturn(l,i.floor,raw(k),remove);
        if(!i.bath.permits(l,i.floor,k))return false;
        if(remove!=null)i.bath.immerse(l,i.floor,k,remove);return true;
    }
    boolean permits(ServerLevel l,QuenchFloor.Layout f,int k){return stock==0&&water>=dose(k)&&!SignalLanes.held(l,worldPosition)&&f.clear(l,k);}
    void immerse(ServerLevel l,QuenchFloor.Layout f,int k,Runnable remove){
        stock=k;water-=dose(k);bound=dose(k);seatDy=f.drop();needed=200*f.drop()*(k==2?3:1);work=0;hold=k==2?40:20;cooled=false;
        remove.run();var dip=k==2?f.ring():List.of(f.seat());double x=0,z=0;for(var p:dip){x+=p.getX()+.5;z+=p.getZ()+.5;}
        l.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,x/dip.size(),f.seat().getY()+.68,z/dip.size(),k==2?4:2,.16,.02,.16,.008);
        setChanged();publish(l);l.scheduleTick(worldPosition,getBlockState().getBlock(),1);
    }
    private void fill(ServerLevel l,QuenchFloor.Layout f){
        if(water+bound>=f.capacity()||nextFill>l.getGameTime())return;
        nextFill=l.getGameTime()+20;int room=Math.min(1000,f.capacity()-water-bound);
        for(var p:f.pipes()){var d=p.face();var line=FluidLine.intake(l,p.pos().relative(d),d.getOpposite());
            if(line.hot()||line.available()<=0)continue;
            try(var tx=Transaction.openRoot()){int n=line.draw(Math.min(room,line.available()),tx);if(n<=0||isRemoved()||shape!=VoxelPlant.read(l,worldPosition))continue;
                water+=n;setChanged();tx.commit();publish(l);return;}
        }
    }
    int purchase(ServerLevel l,QuenchFloor.Layout f,int missing){
        for(var d:Direction.values()){if(d==Direction.DOWN||d==f.output()||VoxelPlantBlock.joined(getBlockState(),d))continue;
            if(missing>=200&&MechanicalPressBlock.shopTeeth(l,worldPosition,d,1)>0)return 200;
            int j=PowerCableBlock.transfer(l,worldPosition,d,Math.min(missing,500),2000,true);if(j>0)return j;
        }return 0;
    }
    boolean coldReturn(ServerLevel l,QuenchFloor.Layout f,Item item,Runnable release){
        var pos=worldPosition.relative(f.output());var box=MechanicalPressBlock.inventory(l,pos);
        if(box!=null){var plan=new ElectricWorkshopBlock.Batch(l);if(!plan.sharedReserve(box,pos,item,1))return false;release.run();setChanged();plan.release();return true;}
        var belt=BeltPortTransfer.at(l,pos,f.output().getOpposite(),true);if(belt==null)return false;
        try(var tx=Transaction.openRoot()){if(belt.insert(0,ItemResource.of(item.getDefaultInstance()),1,tx)!=1)return false;release.run();setChanged();tx.commit();return true;}
    }
    private boolean unload(ServerLevel l,QuenchFloor.Layout f){return coldReturn(l,f,finished(stock),()->{stock=0;cooled=false;work=needed=0;});}
    void step(ServerLevel l){if(isRemoved()||busy||lastStep==l.getGameTime())return;lastStep=l.getGameTime();busy=true;
        try{bind(l,VoxelPlant.read(l,worldPosition));var f=layout;if(f==null)return;fill(l,f);if(tongs.moving())tongs.advance(l,this,f,track);
            if(stock==0||SignalLanes.held(l,worldPosition)||!f.clear(l,stock)||f.drop()!=seatDy)return;
            if(hold>0){hold=Math.max(0,hold-5);if(hold==0){int retired=bound;used+=retired;bound=0;cooled=true;setChanged();
                // One paid dip supplies at most one still. Retire the coolant
                // before touching neighbours, including when two drains see the same tower.
                if(retired>0&&!f.drains().isEmpty())RefluxStillBlock.captureAt(l,retired,f.drains());
            }setChanged();publish(l);return;}
            if(work<needed){int paid=purchase(l,f,needed-work);if(paid<=0)return;work+=paid;lifted+=paid;setChanged();publish(l);return;}
            if(unload(l,f))publish(l);
        }finally{busy=false;}
    }
    Component read(ServerLevel l){var f=layout;if(f==null)return Component.translatable(QuenchParts.K+"form");
        String mode=tongs.moving()?(tongs.cargo==0?"empty_trip":l.getGameTime()<=tongs.deadline?"hot_trip":"cold_trip"):stock==0?"idle":f.drop()!=seatDy||!f.clear(l,stock)?"obstruction":hold>0?"soak":work<needed?"lift":"out";
        return Component.translatable(QuenchParts.K+"read",liquid(),f.capacity(),f.ring().size()==4?Component.translatable(QuenchParts.K+"wide"):Component.translatable(QuenchParts.K+"narrow"),Component.translatable(QuenchParts.K+mode));
    }
    void cartChanged(ServerLevel l){var st=getBlockState();l.sendBlockUpdated(worldPosition,st,st,Block.UPDATE_CLIENTS);}
    private void publish(ServerLevel l){int level=layout==null?0:Math.clamp((liquid()*8+layout.capacity()-1)/layout.capacity(),0,8);
        int s=stock*(cooled?-1:1),pose=stock==0?100:hold>0?0:Math.clamp(100*work/Math.max(1,needed),0,100);
        if(!look&&showLevel==level&&showStock==s&&showPose==pose)return;showLevel=level;showStock=s;showPose=pose;
        var st=getBlockState();l.sendBlockUpdated(worldPosition,st,st,Block.UPDATE_CLIENTS);}
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){if(level instanceof ServerLevel l&&stock!=0){int k=stock;stock=0;Block.popResource(l,p,new ItemStack(cooled?finished(k):raw(k)));}if(level instanceof ServerLevel l&&tongs.cargo!=0){int k=tongs.cargo;tongs.cargo=0;Block.popResource(l,p,new ItemStack(raw(k)));}super.preRemoveSideEffects(p,s);}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);tongs.write(o);o.putInt("bath_water",water);o.putInt("bath_stock",stock);o.putInt("reserved",bound);o.putInt("soak",hold);o.putInt("paid",work);o.putInt("lift",needed);o.putInt("drop",seatDy);o.putBoolean("cooled",cooled);o.putLong("consumed",used);o.putLong("shaft_work",lifted);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);tongs.read(i);water=Math.clamp(i.getIntOr("bath_water",0),0,VoxelPlant.PART_LIMIT*250);stock=Math.clamp(i.getIntOr("bath_stock",0),0,2);bound=stock!=0?Math.clamp(i.getIntOr("reserved",0),0,dose(stock)):0;hold=stock==0?0:Math.clamp(i.getIntOr("soak",0),0,40);needed=Math.clamp(i.getIntOr("lift",0),0,200*3*VoxelPlant.PART_LIMIT);work=Math.clamp(i.getIntOr("paid",0),0,needed);seatDy=Math.clamp(i.getIntOr("drop",0),0,VoxelPlant.PART_LIMIT);cooled=stock!=0&&i.getBooleanOr("cooled",false);used=Math.max(0,i.getLongOr("consumed",0));lifted=Math.max(0,i.getLongOr("shaft_work",0));}
    private CompoundTag sync(boolean full){var n=new CompoundTag();n.putBoolean("cart",track!=null&&!track.berths().isEmpty()||tongs.cargo!=0);n.putLong("where",tongs.at==null?0:tongs.at.subtract(worldPosition).asLong());n.putInt("load",tongs.cargo);n.putLong("warm",tongs.deadline);n.putInt("band",showLevel);n.putInt("piece",showStock);n.putInt("lift",showPose);if(full)n.putIntArray("shape",skin);return n;}
    private void digest(ValueInput i){int k=i.getIntOr("piece",0),pose=i.getIntOr("lift",0);
        long t=level==null?0:level.getGameTime();
        boolean display=i.getBooleanOr("cart",false);long where=i.getLongOr("where",0);
        if(!cartShown||where!=clientCart){previousCart=cartShown?clientCart:where;clientCart=where;glideCart=t;box=null;}
        cartShown=display;loadCart=i.getIntOr("load",0);warmCart=i.getLongOr("warm",0);
        if(k!=showStock||pose!=showPose){clientFrom=k==0||showStock==0?pose:hoist(t,0,false);clientLiftTime=t;}
        showLevel=i.getIntOr("band",0);showStock=k;showPose=pose;i.getIntArray("shape").ifPresent(a->{if(a.length==0||a.length>=2&&(a.length-2)%3==0&&a.length<=2+3*VoxelPlant.PART_LIMIT){skin=a;box=null;}});}
    @Override public void onDataPacket(net.minecraft.network.Connection c,ValueInput i){digest(i);}
    @Override public void handleUpdateTag(ValueInput i){digest(i);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){return sync(true);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this,(e,r)->{boolean s=look;look=false;return sync(s);});}
}
