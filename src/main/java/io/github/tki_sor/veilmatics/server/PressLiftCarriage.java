package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// One actual piece belongs here from the instant it leaves its input until
/// the receiver accepts it. A layout edit can stop the carrier, not duplicate it.
public final class PressLiftCarriage {
    public enum Phase{WAIT_STOCK,WAIT_ROUTE,RETURN,INFEED,LIFT,UNLOAD,WAIT_OUT,STARVED,OBSTRUCTED,AFTER_EDIT}
    private final PressLiftDrum drum=new PressLiftDrum();
    private final PressDockSlide slide=new PressDockSlide();
    private BlockPos seat;
    private @Nullable BlockPos roller,previous;
    private int source=-1_000_000,target=-1_000_000,round,rollCredit;
    private long since,rollAt,rollJ,delivered,lastRideTicks,lastRideJ;
    private int lastDistance;
    private boolean mechanicalPower;
    private @Nullable Direction powerSide;
    private PressLiftDrum.@Nullable Receipt lastLoaded;
    private ItemStack cargo=ItemStack.EMPTY;
    private Phase phase=Phase.WAIT_STOCK;
    public PressLiftCarriage(BlockPos seat){this.seat=seat.immutable();}
    public BlockPos seat(){return seat;}
    public boolean occupied(){return !cargo.isEmpty();}
    public ItemStack cargo(){return cargo.copy();}
    public long dropCount(){return delivered;}
    public long liftJ(){return drum.totalJ();}
    public long transferJ(){return rollJ;}
    public int lastDistance(){return lastDistance;}
    public long lastRideJ(){return lastRideJ;}
    public long lastRideTicks(){return lastRideTicks;}
    public int yQ(){return drum.pose().paidQ();}
    public Phase phase(){return phase;}
    public PressLiftDrum.@Nullable Receipt lastLoaded(){return lastLoaded;}
    public boolean activeClock(){
        return phase!=Phase.WAIT_OUT&&phase!=Phase.WAIT_ROUTE&&phase!=Phase.AFTER_EDIT&&(drum.moving()||occupied());
    }
    private boolean connected(ServerLevel level,PressTowerLiftPlan.Flight f){
        if(powerSide==null)return true; // there is no paid slice to protect yet
        if(mechanicalPower&&f.drives().contains(powerSide)&&MechanicalPressBlock.shopCoupled(level,f.head(),powerSide))return true;
        if(!mechanicalPower&&f.electrical().contains(powerSide)&&PowerCableBlock.connectedSupply(level,f.head(),powerSide))return true;
        // A player may reconnect the same moving machine through a different
        // real power port. Check physical paths without buying or refunding
        // any of the work in the current interval.
        for(var at:f.drives())if((at!=powerSide||!mechanicalPower)&&MechanicalPressBlock.shopCoupled(level,f.head(),at))return true;
        for(var at:f.electrical())if((at!=powerSide||mechanicalPower)&&PowerCableBlock.connectedSupply(level,f.head(),at))return true;
        return false;
    }
    private void purchased(Direction side,boolean byShaft){
        powerSide=side;mechanicalPower=byShaft;
    }
    private void set(Phase p){phase=p;}
    public void holdDetached(){set(Phase.AFTER_EDIT);}
    public void handle(ServerLevel l,PressTowerLiftPlan.Flight f,PlantEnvelope.Plan clearance,boolean enabled){
        long now=l.getGameTime();
        final boolean permitted=enabled;
        final boolean supplied=connected(l,f);
        enabled=permitted&&supplied;
        if(drum.origin()!=null&&(!f.holds(drum.origin())||drum.destination()!=null&&!f.holds(drum.destination()))){
            freeze(now);set(Phase.AFTER_EDIT);return;
        }
        var inputs=f.landings().stream().filter(PressTowerLiftPlan.Landing::inbound).toList();
        var outlets=f.landings().stream().filter(p->!p.inbound()).toList();
        if(drum.origin()==null)
            drum.park(inputs.isEmpty()?f.base():inputs.getFirst().halt());
        if(outlets.isEmpty()||inputs.isEmpty()&&!occupied()){freeze(now);set(Phase.WAIT_ROUTE);return;}
        // Never consume another drive step after the locked cargo route has
        // been removed. A replacement landing on the same guide height may
        // resume the same ride; a different height must not take this piece.
        var locked=occupied()?f.landing(target,false):null;
        if(occupied()&&(locked==null||!hasContact(l,locked,true))){
            freeze(now);set(Phase.WAIT_ROUTE);return;
        }
        if(!slide.done()){
            boolean inbound=!drum.moving();
            var path=f.landing(inbound?source:target,inbound);
            if(path==null||!sameStep(path)){
                freeze(now);set(Phase.AFTER_EDIT);return;
            }
            boolean clear=horizontalClear(l,clearance,path,previous==null?path.halt():previous,
                    roller==null?path.halt():roller);
            slide.tick(now,clear&&enabled);
            set(!enabled?Phase.STARVED:!clear?Phase.OBSTRUCTED:inbound?Phase.INFEED:Phase.UNLOAD);
            // A paused piece cannot start another segment or reach the port
            // merely because the surrounding world's clock advanced.
            if(!clear||!enabled||!slide.done())return;
        }
        if(drum.moving()&&!drum.reached(now)){
            boolean clear=verticalClear(l,f,clearance,drum.pose().y(now),drum.nextY(),drum.carrying());
            var mode=drum.advance(now,clear,permitted,supplied,n->buy(l,f,n));
            set(switch(mode){
                case STARVED,SWITCHED_OFF->Phase.STARVED;
                case OBSTRUCTED->Phase.OBSTRUCTED;
                default->drum.carrying()?Phase.LIFT:Phase.RETURN;
            });return;
        }
        if(drum.moving()&&!drum.carrying())drum.docked(now);
        if(cargo.isEmpty()){
            PressTowerLiftPlan.Landing origin=null;
            for(var in:inputs)if(pull(l,in,false)!=null){origin=in;break;}
            if(origin==null){set(Phase.WAIT_STOCK);return;}
            if(!origin.halt().equals(drum.origin())){
                if(drum.begin(now,drum.origin(),origin.halt(),false))set(Phase.RETURN);
                else set(Phase.WAIT_ROUTE);
                return;
            }
            PressTowerLiftPlan.Landing destination=null;
            for(int i=0;i<outlets.size();i++){
                var next=outlets.get(Math.floorMod(round+i,outlets.size()));
                if(hasContact(l,next,true)&&PressLiftDrum.steps(next.halt().getY()-origin.halt().getY(),true)>0){
                    destination=next;break;
                }
            }
            if(destination==null){set(Phase.WAIT_ROUTE);return;}
            if(check(l,clearance,origin.transfer(),true)!=null){set(Phase.OBSTRUCTED);return;}
            if(!enabled){set(Phase.STARVED);return;}
            ItemStack pulled=pull(l,origin,true);
            if(pulled==null){set(Phase.WAIT_STOCK);return;}
            cargo=pulled;source=origin.halt().getY();target=destination.halt().getY();rollCredit=0;
            previous=roller=origin.transfer();since=now;rollAt=now+PressLiftDrum.WINDOW;
            set(Phase.INFEED);return;
        }
        if(!drum.moving()&&source==drum.origin().getY()){
            var begin=f.landing(source,true);var end=f.landing(target,false);
            if(begin==null||end==null){set(Phase.WAIT_ROUTE);return;}
            if(roller!=null){
                int old=begin.rollers().indexOf(roller);
                if(old<0){set(Phase.AFTER_EDIT);return;}
                var next=old==0?begin.halt():begin.rollers().get(old-1);
                if(step(l,f,clearance,begin,roller,next,now,enabled)){
                    previous=roller;roller=old==0?null:next;since=now;
                    slide.begin(now,PressLiftDrum.WINDOW);
                }
                return;
            }
            if(now-since<PressLiftDrum.WINDOW)return;
            if(drum.begin(now,begin.halt(),end.halt(),true)){previous=null;set(Phase.LIFT);}
            else set(Phase.WAIT_ROUTE);
            return;
        }
        var receiver=locked;
        if(receiver==null||!drum.reached(now)){set(Phase.WAIT_ROUTE);return;}
        // Keep an occupied cabin at its real landing until the terminal
        // can take the piece. No repeated debit while the exit is blocked.
        if(!push(l,receiver,cargo,false)){set(Phase.WAIT_OUT);return;}
        int old=roller==null?-1:receiver.rollers().indexOf(roller);
        if(roller!=null&&old<0){set(Phase.AFTER_EDIT);return;}
        if(old+1<receiver.rollers().size()){
            var toward=receiver.rollers().get(old+1);
            if(step(l,f,clearance,receiver,roller==null?receiver.halt():roller,toward,now,enabled)){
                previous=roller;roller=toward;since=now;slide.begin(now,PressLiftDrum.WINDOW);set(Phase.UNLOAD);}

            return;
        }
        if(now-since<PressLiftDrum.WINDOW)return;
        if(!enabled){set(Phase.STARVED);return;}
        if(!push(l,receiver,cargo,true)){set(Phase.WAIT_OUT);return;}
        lastLoaded=drum.receipt(now);
        lastRideTicks=drum.elapsed(now);lastRideJ=drum.journeyJ();lastDistance=Math.abs(target-source);
        boolean docked=drum.docked(now);
        cargo=ItemStack.EMPTY;roller=previous=null;rollCredit=0;
        delivered=plus(delivered,1);round=round==Integer.MAX_VALUE?0:round+1;
        var home=f.landing(source,true);
        if(docked&&home!=null&&drum.begin(now,receiver.halt(),home.halt(),false))set(Phase.RETURN);
        else set(Phase.WAIT_STOCK);
    }
    private void freeze(long now){
        if(drum.moving()&&!drum.reached(now))drum.advance(now,false,true,n->0);
        if(!slide.done())slide.tick(now,false);
    }
    private static boolean verticalClear(ServerLevel l,PressTowerLiftPlan.Flight f,PlantEnvelope.Plan room,
                                         double y,double nextY,boolean carried){
        var swept=liftSweep(f.base(),f.front(),y,nextY,carried);
        var base=f.base();
        int first=Math.max(base.getY(),(int)Math.floor(swept.minY));
        int last=Math.min(f.top(),(int)Math.ceil(swept.maxY)-1);
        // Static world geometry is checked against the real installed guide
        // corridors. Its own shoes and rails are already allowed there.
        for(int floor=first;floor<=last;floor++){
            var here=new BlockPos(base.getX(),floor,base.getZ());
            if(room.check(l,PressTowerLiftPlan.guideId(here))!=null)return false;
        }
        // Occupancy follows the actual tray and hanging eye, not an entire
        // rail cell. This includes the tray still above a descending floor.
        return l.getEntitiesOfClass(LivingEntity.class,swept,mob->mob.isAlive()&&!mob.isSpectator()).isEmpty();
    }

    static AABB liftSweep(BlockPos axis,Direction front,double y,double nextY,boolean loaded){
        // Matches the retaining shoes/eye in PressLiftGeometry. The loaded
        // envelope covers the carried item held flat on its roller bed.
        boolean alongX=front.getAxis()==Direction.Axis.X;
        double width=alongX?.46:.44, depth=alongX?.44:.46;
        double x=axis.getX()+.5,z=axis.getZ()+.5;
        return new AABB(x-width,Math.min(y,nextY)+.17,z-depth,
                x+width,Math.max(y,nextY)+(loaded?.78:.68),z+depth);
    }
    private static PlantEnvelope.@Nullable Conflict check(ServerLevel l,PlantEnvelope.Plan room,BlockPos p,boolean roller){
        return room.checkActive(l,roller?PressTowerLiftPlan.dockId(p):PressTowerLiftPlan.guideId(p));
    }
    private boolean sameStep(PressTowerLiftPlan.Landing path){
        int from=previous==null?-1:path.rollers().indexOf(previous);
        int to=roller==null?-1:path.rollers().indexOf(roller);
        return (previous==null||from>=0)&&(roller==null||to>=0)&&to==from+(path.inbound()?-1:1);
    }
    private static boolean horizontalClear(ServerLevel l,PlantEnvelope.Plan room,PressTowerLiftPlan.Landing path,
                                           BlockPos from,BlockPos to){
        return check(l,room,from,!from.equals(path.halt()))==null
            && room.checkActive(l,PressTowerLiftPlan.seamId(from,to))==null
            && check(l,room,to,!to.equals(path.halt()))==null;
    }
    private boolean step(ServerLevel l,PressTowerLiftPlan.Flight f,PlantEnvelope.Plan room,
                         PressTowerLiftPlan.Landing path,BlockPos from,BlockPos to,long now,boolean enabled){
        if(now<rollAt)return false;
        if(!horizontalClear(l,room,path,from,to)){set(Phase.OBSTRUCTED);return false;}
        if(!enabled){set(Phase.STARVED);return false;}
        int bought=buy(l,f,PressLiftDrum.STEP_J-rollCredit);rollCredit+=bought;rollJ=plus(rollJ,bought);rollAt=now+PressLiftDrum.WINDOW;
        if(rollCredit<PressLiftDrum.STEP_J){set(Phase.STARVED);return false;}
        rollCredit=0;set(Phase.INFEED);return true;
    }
    private int buy(ServerLevel l,PressTowerLiftPlan.Flight f,int ask){
        if(ask<=0)return 0;
        if(ask==PressLiftDrum.STEP_J)for(var side:f.drives())
            if(MechanicalPressBlock.shopTeeth(l,f.head(),side,1)==1){purchased(side,true);return ask;}
        for(var side:f.electrical()){
            int got=PowerCableBlock.transfer(l,f.head(),side,ask,ask,true);
            if(got>0){purchased(side,false);return got;}
        }
        return 0;
    }
    private static long plus(long a,int n){return a>Long.MAX_VALUE-n?Long.MAX_VALUE:a+n;}
    static boolean hasContact(ServerLevel l,PressTowerLiftPlan.Landing q,boolean output){return contact(l,q,output)!=null;}
    private static @Nullable ResourceHandler<ItemResource> contact(ServerLevel l,PressTowerLiftPlan.Landing q,boolean output){
        if(!TransportBlockEntity.available(l,q.neighbor()))return null;
        var side=q.socket().getOpposite();
        var box=l.getCapability(Capabilities.Item.BLOCK,q.neighbor(),side);
        return box!=null?box:BeltPortTransfer.at(l,q.neighbor(),side,output);
    }
    static @Nullable ItemStack pull(ServerLevel l,PressTowerLiftPlan.Landing q,boolean real){
        var h=contact(l,q,false);if(h==null)return null;
        for(int i=0;i<h.size();i++){
            var raw=h.getResource(i);if(raw.isEmpty())continue;
            try(var tx=Transaction.openRoot()){
                if(h.extract(i,raw,1,tx)!=1)continue;
                var got=raw.toStack(1);
                if(real)tx.commit();
                return got;
            }
        }
        return null;
    }
    static boolean push(ServerLevel l,PressTowerLiftPlan.Landing q,ItemStack cargo,boolean real){
        var h=contact(l,q,true);if(h==null||cargo.isEmpty())return false;
        var one=ItemResource.of(cargo);
        for(int i=0;i<h.size();i++)try(var tx=Transaction.openRoot()){
            if(h.insert(i,one,1,tx)!=1)continue;
            if(real)tx.commit();return true;
        }
        return false;
    }
    public record Picture(BlockPos head,Direction facing,int west,int east,int previousY,int y,long woundAt,
                          @Nullable BlockPos prior,@Nullable BlockPos roller,PressDockSlide.Pose slide,int item,Phase phase,@Nullable Direction power){}
    public Picture picture(PressTowerLiftPlan.Flight f){
        var p=drum.pose();
        return new Picture(f.head(),f.front(),f.crossLeft(),f.crossRight(),p.previousQ(),p.paidQ(),p.measuredAt(),
                previous,roller,slide.pose(),cargo.isEmpty()?0:BuiltInRegistries.ITEM.getId(cargo.getItem()),phase,powerSide);
    }
    public ItemStack recover(){
        var isolated=cargo;
        cargo=ItemStack.EMPTY;roller=previous=null;rollCredit=0;
        return isolated;
    }
    public void save(ValueOutput out){
        out.putLong("seat",seat.asLong());
        if(roller!=null)out.putLong("node",roller.asLong());if(previous!=null)out.putLong("prior",previous.asLong());
        out.store("load",ItemStack.OPTIONAL_CODEC,cargo);
        out.putInt("from_level",source);out.putInt("next_level",target);out.putInt("round",round);
        out.putInt("credit",rollCredit);out.putLong("lift_time",since);out.putLong("next_transfer",rollAt);
        out.putLong("roller_work",rollJ);out.putLong("total_delivered",delivered);out.putLong("last_ticks",lastRideTicks);
        out.putLong("last_work",lastRideJ);out.putInt("last_distance",lastDistance);
        if(powerSide!=null){out.putInt("source_side",powerSide.get3DDataValue());out.putBoolean("source_shaft",mechanicalPower);}
        drum.save(out.child("drum"));var s=slide.state();
        out.putInt("slide_ticks",s.ticks());out.putInt("slide_elapsed",s.elapsed());
        if(lastLoaded!=null)lastLoaded.save(out.child("last_loaded_trip"));
    }
    public static PressLiftCarriage load(ValueInput in){
        var p=new PressLiftCarriage(BlockPos.of(in.getLongOr("seat",0)));
        p.roller=in.getLong("node").map(BlockPos::of).orElse(null);p.previous=in.getLong("prior").map(BlockPos::of).orElse(null);
        p.cargo=in.read("load",ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY).copyWithCount(1);
        p.source=in.getIntOr("from_level",-1_000_000);p.target=in.getIntOr("next_level",-1_000_000);
        p.round=Math.max(0,in.getIntOr("round",0));p.rollCredit=Math.clamp(in.getIntOr("credit",0),0,PressLiftDrum.STEP_J-1);
        p.since=in.getLongOr("lift_time",0);p.rollAt=in.getLongOr("next_transfer",0);
        p.rollJ=Math.max(0,in.getLongOr("roller_work",0));p.delivered=Math.max(0,in.getLongOr("total_delivered",0));
        p.lastRideTicks=in.getLongOr("last_ticks",0);p.lastRideJ=in.getLongOr("last_work",0);p.lastDistance=in.getIntOr("last_distance",0);
        int found=in.getIntOr("source_side",-1);
        if(found>=0&&found<6){p.powerSide=Direction.from3DDataValue(found);p.mechanicalPower=in.getBooleanOr("source_shaft",false);}
        in.child("drum").ifPresent(p.drum::load);
        p.slide.restore(new PressDockSlide.State(in.getIntOr("slide_ticks",0),in.getIntOr("slide_elapsed",0)),p.since);
        p.lastLoaded=in.child("last_loaded_trip").map(PressLiftDrum.Receipt::load).orElse(null);
        return p;
    }
}
