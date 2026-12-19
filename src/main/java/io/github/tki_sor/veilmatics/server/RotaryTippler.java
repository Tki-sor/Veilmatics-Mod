package io.github.tki_sor.veilmatics.server;

import java.util.UUID;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A terminal-mounted tippler. The parked entity owns its freight until the
/// physical pit accepts it. The cycle holds only a wagon identity and motor travel.
public final class RotaryTippler {
    private static final TagKey<Item> BULK = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath("veilmatics", "bucket_elevator_bulk"));
    private static final int TURN = 40, HOLD = 50, HOME = 80, END = 90, J = 100;
    // A motor pays J per moving tick; the shared cable rates consumers per window.
    private static final int MOTOR_WINDOW_J = J * PowerWindow.TICKS;
    private @Nullable UUID lock;
    private @Nullable UUID released;
    private int step, charge, handed, sign;
    private boolean retreat, footprint, formed;
    private String reason = "idle";
    private int publicId = -1;
    private boolean previousMoving;
    private @Nullable BlockPos obstacle,previousObstacle;
    private long receivedAt=-1,spillAt=-100,nextPitRead;
    private int pitStock,aboard,deliveredPulse;
    // The dock deliberately redacts its authoritative lock UUID from the update
    // tag. Pair the ephemeral entity ID with a read-only render discriminator.
    private long publicKey;
    private static long viewKey(UUID id){return id.getMostSignificantBits()^Long.rotateLeft(id.getLeastSignificantBits(),17);}
    private int spillMaterial,spillSize,spillDepth=1;
    public int pitStock(){return pitStock;}
    public int visibleCargo(){return aboard;}
    public int lastBatch(){return deliveredPulse;}
    public boolean holdsClient(MinecartChest car){return publicId==car.getId() && viewKey(car.getUUID())==publicKey;}
    public static float ease(float value){float t=Math.clamp(value,0f,1f);return t*t*(3f-2f*t);}
    public static float lid(float stroke){return TipplerTravel.MAX_LID*ease((Math.min(stroke,90-stroke)-7)/9f);}
    public static float hook(float stroke){return ease((Math.min(stroke,90-stroke)-4)/3f);}
    // The native 26.4 cart's 20 x 16 pixel tub, not just the 14-pixel chest
    // accessory, must fit between the inside faces. Preserve >0.5px per end.
    public static final float CART_HALF_LENGTH=10f, RING_LIP=1.42f, RING_STATION=12f;
    private static int oreKind(Item cargo){
        if(cargo==net.minecraft.world.item.Items.RAW_COPPER)return 1;
        if(cargo==net.minecraft.world.item.Items.SAND)return 2;
        if(cargo==net.minecraft.world.item.Items.GRAVEL)return 3;
        if(cargo==CRUSHED_IRON.get())return 4;
        if(cargo==CRUSHED_COPPER.get())return 5;
        return 0;
    }
    private Item spillItem(){return switch(spillMaterial){
        case 1->net.minecraft.world.item.Items.RAW_COPPER;case 2->net.minecraft.world.item.Items.SAND;
        case 3->net.minecraft.world.item.Items.GRAVEL;case 4->CRUSHED_IRON.get();case 5->CRUSHED_COPPER.get();
        default->net.minecraft.world.item.Items.RAW_IRON;};}
    public float spillAge(long now,float partial){return (float)(now-spillAt)+partial;}
    public int spillMaterial(){return spillMaterial;}
    public int spillSize(){return spillSize;}
    public int spillDepth(){return spillDepth;}
    public float visualStep(long now,float partial){
        if(receivedAt<0)receivedAt=now;
        return Math.min(END,step+(previousMoving?Math.clamp(now-receivedAt+partial,0f,3.99f):0));
    }
    private int previousBand = -1,previousHand=0;
    private String previousReason = "";
    boolean active() { return lock != null; }
    public boolean footprint() { return footprint; }
    public boolean attached() { return formed && sign != 0; }
    void unmount(ShuttleDockEntity dock,ServerLevel level){
        if(!footprint||active())return;
        footprint=false;formed=false;released=null;sign=0;handed=0;publicId=-1;finish(dock,level,"idle",false,true);
    }
    public int sign() { return sign; }
    public int cartId() { return publicId; }
    public boolean moving() { return previousMoving; }
    public int step() { return step; }
    public Component status() {return obstacle==null?Component.translatable("status.veilmatics.tippler."+reason,handed)
            :Component.translatable("status.veilmatics.tippler."+reason,obstacle.getX(),obstacle.getY(),obstacle.getZ());}
    public boolean pointAtObstacle(ServerLevel l,net.minecraft.world.entity.player.Player viewer){
        if(obstacle==null || !(viewer instanceof net.minecraft.server.level.ServerPlayer to))return false;
        for(double x:new double[]{-.025,1.025})for(double y:new double[]{-.025,1.025})for(double z:new double[]{-.025,1.025})
            l.sendParticles(to,net.minecraft.core.particles.ParticleTypes.END_ROD,false,false,
                    obstacle.getX()+x,obstacle.getY()+y,obstacle.getZ()+z,1,0,0,0,0);
        return true;
    }
    private boolean blocked(ShuttleDockEntity d,ServerLevel l,String cause,BlockPos where){
        if(!active())formed=false;
        obstacle=where;return stop(d,l,cause);
    }
    static boolean installed(ServerLevel l, BlockPos rail) {
        BlockState s=PowerCableBlock.loaded(l,rail.below());
        return s!=null&&s.is(TIPPLER_CRADLE.get());
    }
    public static boolean held(MinecartChest car) {
        var l=car.level();
        var rail=car.getCurrentBlockPosOrRailBelow();
        if(!(l instanceof ServerLevel level))return false;
        for(var d:Direction.Plane.HORIZONTAL) {
            var be=TransportBlockEntity.present(level,rail.relative(d));
            if(be instanceof ShuttleDockEntity dock && dock.face()==d.getOpposite()
                    && car.getUUID().equals(dock.tippler.lock))return true;
        }
        return false;
    }

    private static void hold(MinecartChest car,BlockPos rail){
        if(car.getDeltaMovement().lengthSqr()>1e-8)car.needsSync=true;
        car.setDeltaMovement(0,0,0);
        // Only center the wagon already occupying this berth, never retrieve
        // a lost cart or move a different entity in from another chunk.
        double x=rail.getX()+.5,z=rail.getZ()+.5;
        if(Math.abs(car.getX()-x)>.001 || Math.abs(car.getZ()-z)>.001){
            car.setPos(x,car.getY(),z);car.needsSync=true;
        }
    }

    private static boolean aligned(ServerLevel l, BlockPos p, Direction axis, net.minecraft.world.level.block.Block block) {
        var s=PowerCableBlock.loaded(l,p);
        return s!=null && s.is(block) && s.getValue(TipplerPart.FACE).getAxis()==axis.getAxis();
    }
    private static boolean emptySpace(ServerLevel l, BlockPos p) {
        var s=PowerCableBlock.loaded(l,p);
        return s!=null && s.getCollisionShape(l,p).isEmpty();
    }
    private static int handedness(ServerLevel l,BlockPos bed,Direction track) {
        var side=track.getClockWise();
        boolean a=aligned(l,bed.relative(side),side,TIPPLER_DRIVE.get());
        boolean b=aligned(l,bed.relative(side.getOpposite()),side,TIPPLER_DRIVE.get());
        return a==b?0:a?1:-1;
    }
    static @Nullable ItemStack bulk(MinecartChest car) {
        ItemStack sample=ItemStack.EMPTY;
        for(int i=0;i<car.getContainerSize();i++){
            var s=car.getItem(i);
            if(s.isEmpty())continue;
            if(!s.is(BULK) || !s.isComponentsPatchEmpty()
                    || !sample.isEmpty() && !ItemStack.isSameItemSameComponents(sample,s))return null;
            sample=s;
        }
        return sample;
    }
    private static int count(Container c) {
        int total=0;
        for(int i=0;i<c.getContainerSize();i++)total+=c.getItem(i).getCount();
        return total;
    }
    private static int space(Container pit,ItemStack sample) {
        int total=0;
        for(int i=0;i<pit.getContainerSize();i++) {
            var slot=pit.getItem(i);
            if((slot.isEmpty() || ItemStack.isSameItemSameComponents(slot,sample))&&pit.canPlaceItem(i,sample))
                total+=Math.max(0,pit.getMaxStackSize(sample)-slot.getCount());
        }
        return total;
    }
    private static int discharge(MinecartChest car, Container pit) {
        int n=0;
        for(int i=0;i<car.getContainerSize();i++){
            var src=car.getItem(i);
            if(src.isEmpty())continue;
            for(int j=0;j<pit.getContainerSize()&&!src.isEmpty();j++){
                var dst=pit.getItem(j);
                if(!pit.canPlaceItem(j,src)||!dst.isEmpty()&&!ItemStack.isSameItemSameComponents(src,dst))continue;
                int qty=Math.min(src.getCount(),Math.max(0,pit.getMaxStackSize(src)-dst.getCount()));
                if(qty==0)continue;
                var result=src.copyWithCount(dst.getCount()+qty);
                car.removeItem(i,qty);
                pit.setItem(j,result);
                src=car.getItem(i);
                n+=qty;
            }
        }
        if(n>0){car.setChanged(); pit.setChanged();}
        return n;
    }

    /// Steps are driven by actual measured energy, in a 100 J per tick motor.
    /// A stalled floor or an absent chunk cannot advance the mechanical clock.
    boolean advance(ServerLevel l,ShuttleDockEntity dock,BlockPos rail,Direction f,
                    @Nullable MinecartChest car,boolean crowd) {
        var bed=rail.below(); var side=f.getClockWise();
        if(!installed(l,rail)&&!active()){sign=0;return false;}
        footprint=true;obstacle=null;
        int hand=handedness(l,bed,f);
        if(!active())sign=hand;
        publicId=car!=null && car.getUUID().equals(lock)?car.getId():-1;
        // A pending stroke owns this physical wagon, including while the motor
        // is unpowered, the pit is full, or a ring is temporarily removed.
        if(publicId>=0 && rail.equals(car.getCurrentBlockPosOrRailBelow())) hold(car,rail);
        // First actionable fault on the two identifiable bearing seats; no extra pass over a good assembly.
        String fault=!aligned(l,bed,f,TIPPLER_CRADLE.get()) ? "cradle_axis"
                : !aligned(l,bed.relative(f.getOpposite()),f,TIPPLER_RING.get()) ? "terminal_ring"
                : !aligned(l,bed.relative(f),f,TIPPLER_RING.get()) ? "approach_ring"
                : hand==0 ? "single_drive" : active() && hand!=sign ? "drive_side" : "";
        formed=fault.isEmpty();
        // Installed equipment must not take over a signed loading, filtered delivery, or tank order.
        // A wagon already held halfway through travel remains guarded until safely released.
        if(!active()&&!dock.bulkUnloadOrder()){finish(dock,l,"idle",false,false);return false;}
        if(!formed)return stop(dock,l,fault);
        // Only the actual receiving inventory is sampled. Stop after it drains.
        if(pitStock>0 && l.getGameTime()>=nextPitRead){
            nextPitRead=l.getGameTime()+4;
            var target=bed.relative(sign>0?side.getOpposite():side).below(spillDepth);
            var dst=FreightBay.find(l,target);int current=dst==null?0:dst.countItem(spillItem());
            if(current!=pitStock){pitStock=current;dock.setChanged();dock.tipplerPublish(l);}
        }
        var drive=bed.relative(sign>0?side:side.getOpposite());
        var dischargeSide=sign>0?side.getOpposite():side;
        var crown=TipplerClearance.ringBlock(l,rail,dock.getBlockPos(),f);
        if(crown!=null)return blocked(dock,l,"ring_clearance",crown);
        var travel=TipplerTravel.blocked(l,rail,dock.getBlockPos(),f,dischargeSide,!active(),step);
        if(travel!=null)return blocked(dock,l,travel.key(),travel.pos());
        // A lower pit is legal; a vertical mouth must be empty through to its box.
        Container pit=null;int foundDepth=1;
        var throat=bed.relative(dischargeSide);
        // The pit and drive may straddle a chunk border. Do not buy another swing
        // step while the receiving installation is only visible, not ticking.
        if(!FreightBay.online(l,throat) || !TransportBlockEntity.available(l,drive))
            return stop(dock,l,"unloaded");
        for(int depth=1;depth<=4;depth++) {
            var p=throat.below(depth);
            if(depth==1&&!TipplerTravel.chuteOpen(l,throat,dischargeSide,0))return blocked(dock,l,"fall_clearance",throat);
            pit=FreightBay.find(l,p);
            if(pit!=null){foundDepth=depth;break;}
            if(!TipplerTravel.chuteOpen(l,p,dischargeSide,depth))return blocked(dock,l,"fall_clearance",p);
        }
        if(pit==null)return blocked(dock,l,"pit_missing",throat.below());
        if(car==null&&!crowd&&!active()){released=null;dock.clearTipplerReceipt();}
        if(crowd || car==null || active()&&!car.getUUID().equals(lock))
            return stop(dock,l,crowd?"crowd":active()?"missing":"idle");
        if(!dock.tipplerAligned(car,rail,f) || !dock.tipplerSet(l) )
            return stop(dock,l,"park");
        ItemStack sample=bulk(car);
        if(!active()){
            if(car.getUUID().equals(released))return stop(dock,l,"manual");
            if(dock.tipplerReleasing(car)) return false;
            if(sample==null||sample.isEmpty())return stop(dock,l,sample==null?"cargo":"empty");
            if(pit==null||space(pit,sample)<count(car))return stop(dock,l,"pit");
            if(PowerCableBlock.transfer(l,drive,null,J,MOTOR_WINDOW_J,false)<1)return stop(dock,l,"power");
            lock=car.getUUID(); publicId=car.getId();retreat=false;step=charge=handed=0;
            aboard=count(car);spillMaterial=oreKind(sample.getItem());deliveredPulse=spillSize=0;
            spillAt=-100;spillDepth=foundDepth;pitStock=pit.countItem(sample.getItem());
        }
        hold(car,rail);
        if(!retreat && step==TURN) {
            if(sample==null)return stop(dock,l,"cargo");
            if(!sample.isEmpty() && (pit==null || space(pit,sample)==0))return stop(dock,l,"pit");
        }
        if(step>=END) {
            if(!retreat&&(!car.isEmpty()||handed==0))return stop(dock,l,"cargo");
            boolean send=!retreat;
            lock=null; publicId=-1; retreat=false; step=0; charge=0;
            if(send)dock.tipplerReceived(car);else released=car.getUUID();
            finish(dock,l,"ready",false,true);
            return true;
        }
        int paid=charge>=J?0:PowerCableBlock.transfer(l,drive,null,J-charge,MOTOR_WINDOW_J,true);
        charge+=paid;
        if(charge<J){if(paid>0)dock.setChanged();return stop(dock,l,"power");}
        // Open the gate only on a paid stroke. If a receiver fills partway,
        // retain both the exact items in this wagon and this one gate stroke.
        if(!retreat && step==TURN && sample!=null && !sample.isEmpty() && pit!=null) {
            int moved=discharge(car,pit);handed+=moved;aboard=count(car);
            if(moved>0){
                spillAt=l.getGameTime();spillSize=Math.min(7,moved);deliveredPulse=moved;spillDepth=foundDepth;
                pitStock=pit.countItem(spillItem());nextPitRead=l.getGameTime()+4;
                dock.tipplerPublish(l);
            }
            dock.setChanged();WagonLoad.taken(l,car);
            if(!car.isEmpty())return stop(dock,l,"pit");
        }
        charge=0;step++;
        dock.setChanged();
        finish(dock,l,retreat?"return":step<=7?"clamp":step<=16?"open":step<=TURN?"turn":step<=HOLD?"dump":step<=71?"return":step<=83?"close":"release",true,false);
        return true;
    }

    private boolean stop(ShuttleDockEntity dock,ServerLevel l,String why) {
        finish(dock,l,why,false,false);
        return true;
    }
    private void finish(ShuttleDockEntity dock,ServerLevel l,String why,boolean moving,boolean force) {
        reason=why;
        if(force||!java.util.Objects.equals(previousObstacle,obstacle)||previousHand!=sign||moving!=previousMoving||!previousReason.equals(reason)||step/4!=previousBand) {
            previousObstacle=obstacle;previousHand=sign;previousMoving=moving;previousReason=reason;previousBand=step/4;
            dock.tipplerPublish(l);
        }
    }
    boolean recover() {
        if(lock==null){if(released==null)return false;released=null;return true;}
        // A symmetric return starts from exactly the same pose, without refunding a receipt.
        if(step<TURN)step=END-step;else if(step<HOLD)step=HOLD;
        retreat=true;return true;
    }
    public static float angle(float tick){return 150f*ease((Math.min(tick,90-tick)-19f)/21f);}
    void write(ValueOutput out) {
        if(obstacle!=null)out.putLong("rotary_obstacle",obstacle.asLong());
        if(formed)out.putBoolean("rotary_formed",true);
        if(footprint)out.putBoolean("rotary_installed",true);
        if(sign!=0)out.putInt("rotary_side",sign);
        if(released!=null)out.putString("rotary_released",released.toString());
        if(lock!=null)out.putString("rotary_wagon",lock.toString());
        if(publicId>=0 && lock!=null){out.putInt("rotary_view",publicId);out.putLong("rotary_view_key",viewKey(lock));}
        out.putInt("rotary_tick",step);out.putInt("rotary_charge",charge);
        out.putLong("rotary_spill",spillAt);out.putInt("rotary_spill_kind",spillMaterial);out.putInt("rotary_spill_size",spillSize);
        if(spillDepth!=1)out.putInt("rotary_spill_depth",spillDepth);
        out.putInt("rotary_pit_stock",pitStock);out.putInt("rotary_aboard",aboard);out.putInt("rotary_pulse",deliveredPulse);
        out.putInt("rotary_delivered",handed);
        out.putString("rotary_reason",reason);out.putBoolean("rotary_return",retreat);
        out.putBoolean("rotary_moving",previousMoving);
    }
    void read(ValueInput in) {
        long spot=in.getLongOr("rotary_obstacle",Long.MIN_VALUE);obstacle=spot==Long.MIN_VALUE?null:BlockPos.of(spot);
        formed=in.getBooleanOr("rotary_formed",false);
        sign=Integer.signum(in.getIntOr("rotary_side",0));footprint=in.getBooleanOr("rotary_installed",sign!=0);
        try{lock=UUID.fromString(in.getStringOr("rotary_wagon",""));}catch(IllegalArgumentException e){lock=null;}
        try{released=UUID.fromString(in.getStringOr("rotary_released",""));}catch(IllegalArgumentException e){released=null;}
        publicId=in.getIntOr("rotary_view",-1);publicKey=in.getLongOr("rotary_view_key",0);step=Math.clamp(in.getIntOr("rotary_tick",0),0,END);
        charge=Math.clamp(in.getIntOr("rotary_charge",0),0,J);handed=Math.max(0,in.getIntOr("rotary_delivered",0));
        spillAt=in.getLongOr("rotary_spill",-100);spillMaterial=in.getIntOr("rotary_spill_kind",0);spillSize=Math.clamp(in.getIntOr("rotary_spill_size",0),0,7);
        pitStock=Math.max(0,in.getIntOr("rotary_pit_stock",0));aboard=Math.max(0,in.getIntOr("rotary_aboard",0));deliveredPulse=Math.max(0,in.getIntOr("rotary_pulse",0));
        spillDepth=Math.clamp(in.getIntOr("rotary_spill_depth",1),1,4);
        reason=in.getStringOr("rotary_reason","idle");retreat=in.getBooleanOr("rotary_return",false);
        previousMoving=in.getBooleanOr("rotary_moving",false); previousBand=-1;previousReason="";receivedAt=-1;
    }
}
