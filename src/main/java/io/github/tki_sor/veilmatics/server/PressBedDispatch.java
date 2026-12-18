package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// Live traversal of the horizontal press's installed feed and ejection
/// pieces. Each transacted move has one world owner, on one actual rail cell.
public final class PressBedDispatch {
    private static final int STEP=BeltTransfer.STANDARD_TICKS;
    private final PressBedRoute plan;
    private final PressSideClearance.Layout clearance;
    private final List<Merge> internal;
    private final List<PressBedRoute.Seat> terminals;
    private final Map<BlockPos,BlockPos> intakeDies,feedDies;
    // Only a settled parcel that actually failed to leave its fitted end
    // can apply backpressure. The shared end is the identity, not the die.
    private final HashSet<BlockPos> blockedEnds=new HashSet<>();
    private record Live(Map<BlockPos,PressBedSeat> seats,Map<BlockPos,PressSideClearance.Load> loads){}
    private static final class Merge {
        final BlockPos to;
        final List<PressSideClearance.Hop> from;
        int next;
        Merge(BlockPos to,List<PressSideClearance.Hop> paths){this.to=to;from=List.copyOf(paths);}
        // A failed probe or an elapsed tick does not consume anyone's turn.
        void delivered(int accepted){next=(accepted+1)%from.size();}
    }

    private PressBedDispatch(PressBedRoute plan,PressSideClearance.Layout clearance,
                            List<PressSideClearance.Hop> internal,List<PressBedRoute.Seat> terminals){
        this.plan=plan;this.clearance=clearance;this.terminals=List.copyOf(terminals);
        var destinations=new LinkedHashMap<BlockPos,List<PressSideClearance.Hop>>();
        for(var h:internal)destinations.computeIfAbsent(h.to(),ignored->new ArrayList<>()).add(h);
        this.internal=destinations.entrySet().stream().map(e->new Merge(e.getKey(),e.getValue())).toList();
        var throats=new LinkedHashMap<BlockPos,BlockPos>();var feeding=new LinkedHashMap<BlockPos,BlockPos>();
        for(var feed:plan.feeds().values()){
            throats.put(feed.throat().at(),feed.die());
            for(var contact:feed.contacts())feeding.put(contact.at(),feed.die());
        }
        intakeDies=Map.copyOf(throats);feedDies=Map.copyOf(feeding);
    }

    public static PressBedDispatch compile(VoxelPlant.Snapshot shape,List<PressBedRoute.Die> dies) {
        var routes=PressBedRoute.read(shape,dies);
        var all=new LinkedHashSet<PressSideClearance.Hop>();
        var local=new LinkedHashSet<PressSideClearance.Hop>();
        for(var mode:List.of(routes.feeds(),routes.ejects())){
            for(var route:mode.values()){
                var c=route.contacts();
                boolean into=route.flow()==PressBedRoute.Flow.IN;
                all.add(into?hop(c.getFirst().at(),route.die()):hop(route.die(),c.getFirst().at()));
                // Walk the true hops, independent of arrival order. Native
                // target slots isolate ambiguous merges and full receivers.
                for(int i=1;i<c.size();i++){
                    var a=c.get(i-1).at();var b=c.get(i).at();
                    var h=into?hop(b,a):hop(a,b);
                    all.add(h);local.add(h);
                }
            }
        }
        return new PressBedDispatch(routes,PressSideClearance.compile(shape,all),List.copyOf(local),
                routes.seats().values().stream().filter(PressBedRoute.Seat::terminal).toList());
    }
    public PressBedRoute plan(){return plan;}
    public PlantEnvelope.Plan envelope(){return clearance.envelope();}
    public boolean feedRequested(BlockPos die){return plan.feedRequested().contains(die);}
    public boolean ejectRequested(BlockPos die){return plan.ejectRequested().contains(die);}

    /// Report only the last real failed transfer from this fitted output.
    /// Never simulate an item insertion just to populate a probe.
    @Nullable BlockPos rejectedOutlet(BlockPos at,net.minecraft.core.Direction facing){
        if(!blockedEnds.contains(at))return null;
        var end=plan.seats().get(at);
        return end!=null&&end.terminal()&&end.flow()==PressBedRoute.Flow.OUT&&end.outward()==facing
                ?end.outside():null;
    }

    /// Only the formed, physically connected first nest supplies the die.
    /// A present but incomplete route never falls back to a hidden direct port.
    public @Nullable ResourceHandler<ItemResource> supplier(ServerLevel level,BlockPos die){
        var route=plan.feeds().get(die);
        if(route==null)return null;
        var at=route.throat().at();var seat=present(level,at);var entry=hop(at,die);
        if(seat==null||clearance.blocked(level,entry,at,nearby(loads(level).loads(),entry))!=null||
                !(TransportBlockEntity.present(level,die) instanceof PressBayEntity bed)||
                !seat.stageFeed(level,die,bed.job().lot(),STEP))return null;
        return seat.supplier();
    }

    /// Preflight checks capacity at the real first pusher, without requiring
    /// empty mold space while its own just-fed workpiece awaits capture.
    public @Nullable ResourceHandler<ItemResource> previewReceiver(ServerLevel level,BlockPos die){
        var path=plan.ejects().get(die);
        if(path==null||blockedEnds.contains(path.end().at()))return null;
        var at=path.throat().at();var seat=present(level,at);
        return seat==null?null:seat.receiver(die,STEP);
    }

    /// Called only after the active ram has climbed to its inspected safe
    /// elevation. On rejection the real printed piece still owns the die.
    public @Nullable ResourceHandler<ItemResource> receiver(ServerLevel level,BlockPos die){
        var route=plan.ejects().get(die);
        if(route==null)return null;
        var at=route.throat().at();var seat=present(level,at);var exit=hop(die,at);
        if(seat==null||clearance.blocked(level,exit,die,nearby(loads(level).loads(),exit))!=null)return null;
        return seat.receiver(die,STEP);
    }

    /// The ram cannot start over an unreceived inbound billet on its own
    /// die, or an already paid ejection still leaving that die. Look only
    /// at the four real neighbors, even if a local edit removed the route.
    /// An already accepted die-owned workpiece and a distant full exit do
    /// not block this local ram. The caller accepts a settled infeed before
    /// making this check for a new stroke.
    public boolean dieClear(ServerLevel level,BlockPos die){
        var incoming=plan.feeds().get(die);var outgoing=plan.ejects().get(die);
        for(var face:net.minecraft.core.Direction.Plane.HORIZONTAL){
            var p=die.relative(face);
            if(!TransportBlockEntity.available(level,p)){
                if(incoming!=null&&incoming.throat().at().equals(p)||outgoing!=null&&outgoing.throat().at().equals(p))return false;
                continue;
            }
            if(!(TransportBlockEntity.present(level,p) instanceof PressBedSeat seat)||!seat.occupied())continue;
            if(die.equals(seat.stagedDie()))return false;
            if(seat.occupiedMoving()&&die.equals(seat.previous())&&p.equals(seat.motionTarget()))return false;
        }
        return true;
    }

    /// Returns whether a genuine purchased/captured piece still needs a loaded
    /// tick. Idle presses don't continuously scan the shape or all chunk parts.
    public boolean tick(ServerLevel level,boolean enabled){
        return tick(level,enabled,ignored->true);
    }

    /// Only the first paid ejection and last paid infeed depend on a
    /// particular mold's roof being clear. A separate ram or a distant belt
    /// may keep working without changing the reserved piece's real pose.
    public boolean tick(ServerLevel level,boolean enabled,Predicate<BlockPos> safeTool){
        return tick(level,enabled,safeTool,ignored->true);
    }

    /// Physical tool clearance, not available power, gates a new deposit.
    /// Established goods remain owned by their existing seat. Finished
    /// goods can leave even when a replacement tool cannot reach its bed.
    public boolean tick(ServerLevel level,boolean enabled,Predicate<BlockPos> safeTool,Predicate<BlockPos> canFeed){
        return tick(level,enabled,safeTool,canFeed,ignored->true);
    }

    /// A full outlet rejects new parcels at the actual outside entrance.
    /// Inner parcels already own their rails and can reach a safe wait.
    public boolean tick(ServerLevel level,boolean enabled,Predicate<BlockPos> safeTool,Predicate<BlockPos> canFeed,
                        Predicate<BlockPos> admitFeed){
        return advanceRails(level,enabled,safeTool,canFeed,admitFeed).needsNextTick(level);
    }

    /// Test live references only after the shared drive has also visited the dies.
    /// A safe-top discharge or a staged infeed can acquire the first moving
    /// parcel *after* the rails were serviced, without an already-moving belt.
    /// Keep the references local to this pass; do not rescan or retain the world.
    record Pass(boolean enabled,java.util.Collection<PressBedSeat> seats) {
        boolean needsNextTick(ServerLevel level){
            for(var seat:seats){
                if(seat.isRemoved()||!seat.occupiedMoving())continue;
                if(enabled)return true;
                // A finished die may release its parcel even under a cabinet
                // stop. Hold a newly acquired rail at its real start; the
                // pause packet must not forecast travel before power resumes.
                if(seat.pose().duration()>0)seat.advance(level,false);
            }
            return false;
        }
    }

    Pass advanceRails(ServerLevel level,boolean enabled,Predicate<BlockPos> safeTool,Predicate<BlockPos> canFeed,
                      Predicate<BlockPos> admitFeed){
        if(plan.seats().isEmpty())return new Pass(enabled,List.of());
        var current=loads(level);
        for(var e:current.seats().entrySet()){
            var at=e.getKey();var seat=e.getValue();
            if(!seat.occupiedMoving())continue;
            var previous=seat.previous();
            var to=seat.motionTarget();
            boolean can=enabled&&previous!=null&&previous.distManhattan(to)==1;
            // Staging is owned by the intake until accepted; once leaving
            // a die the previous endpoint is its real local bed, not the
            // first external storage box or an unrelated prototype seat.
            var source=can&&TransportBlockEntity.present(level,previous) instanceof PressBayEntity die?die:null;
            if(can&&seat.stagedDie()!=null)can=safeTool.test(to)&&canFeed.test(to);
            else if(can&&source!=null)can=safeTool.test(previous);
            if(can){
                var segment=hop(previous,to);
                var liveLoads=slideBlockers(current,seat,segment,source);
                double from=seat.authoritativeProgress(),next=seat.nextProgress();
                if(clearance.envelope().parts().containsKey(previous))
                    can=clearance.blockedSlice(level,segment,at,liveLoads,from,next)==null;
                else{
                    var tip=plan.seats().get(at);
                    can=tip.flow()==PressBedRoute.Flow.IN&&tip.terminal()&&tip.outside().equals(previous)
                            &&external(level,tip)!=null
                            &&PressSideClearance.occupied(segment.slice(from,next),at,liveLoads)==null;
                }
            }
            seat.advance(level,can);
            remember(current.loads(),at,seat);
        }
        if(enabled){
            // First make room at the true outside receiving face. A blocked
            // container or turned-around belt leaves the last piece in place.
            blockedEnds.clear();
            for(var end:terminals)if(end.flow()==PressBedRoute.Flow.OUT){
                var tail=current.seats().get(end.at());
                if(tail==null||!tail.occupied()||tail.occupiedMoving())continue;
                if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)continue;
                if(move(tail.supplier(),external(level,end)))remember(current.loads(),end.at(),tail);
                else blockedEnds.add(end.at());
            }
            for(var gate:internal){
                if(!accepting(gate.to,canFeed))continue;
                var b=current.seats().get(gate.to);
                if(b==null||b.occupiedMoving())continue;
                for(int i=0;i<gate.from.size();i++){
                    var served=(gate.next+i)%gate.from.size();var h=gate.from.get(served);
                    var a=current.seats().get(h.from());
                    if(a==null||!a.occupied()||a.occupiedMoving()||
                            clearance.blocked(level,h,h.from(),nearby(current.loads(),h))!=null)continue;
                    if(move(a.supplier(),incoming(level,b,h.from()))){
                        remember(current.loads(),h.from(),a);
                        current.loads().put(h.to(),PressSideClearance.Load.sweeping(h.to(),h));
                        gate.delivered(served);
                        break;
                    }
                }
            }
            for(var end:terminals)if(end.flow()==PressBedRoute.Flow.IN&&
                    accepting(end.at(),canFeed)&&accepting(end.at(),admitFeed)){
                var tip=current.seats().get(end.at());
                if(tip==null)continue;
                var handoff=hop(end.outside(),end.at());
                // A just-vacated owner slot can still have the tail of the
                // previous parcel physically across it. Don't insert through it.
                if(PressSideClearance.occupied(handoff.sweep(),end.at(),nearby(current.loads(),handoff))==null
                        &&move(external(level,end),incoming(level,tip,end.outside())))
                    current.loads().put(end.at(),PressSideClearance.Load.sweeping(end.at(),handoff));
            }
        }
        return new Pass(enabled,current.seats().values());
    }

    private boolean accepting(BlockPos part,Predicate<BlockPos> canFeed){
        var die=feedDies.get(part);
        return die==null||canFeed.test(die);
    }

    public void skin(ServerLevel l,VoxelPlant.Snapshot shape){
        for(var p:shape.parts().values()){
            if(!(p.state().getBlock() instanceof PressBedTransferBlock))continue;
            var actual=PowerCableBlock.loaded(l,p.pos());
            if(actual==null||actual.getBlock()!=p.state().getBlock())continue;
            var seat=plan.seats().get(p.pos());
            var fitted=PressBedTransferBlock.fitted(actual,seat);
            if(seat==null&&l.getBlockEntity(p.pos()) instanceof PressBedSeat rider)rider.advance(l,false);
            if(fitted!=actual)l.setBlock(p.pos(),fitted,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private Live loads(ServerLevel l){
        var seats=new LinkedHashMap<BlockPos,PressBedSeat>();
        var loads=new LinkedHashMap<BlockPos,PressSideClearance.Load>();
        for(var at:plan.seats().keySet()){
            var seat=present(l,at);if(seat==null)continue;
            seats.put(at,seat);remember(loads,at,seat);
        }
        // The die owns the actual stationary workpiece between arrival and ejection.
        for(var die:plan.feeds().keySet())rememberDie(l,loads,die);
        for(var die:plan.ejects().keySet())if(!plan.feeds().containsKey(die))rememberDie(l,loads,die);
        return new Live(seats,loads);
    }

    private static void remember(Map<BlockPos,PressSideClearance.Load> loads,BlockPos at,PressBedSeat seat){
        if(!seat.occupied()||!seat.occupiesDeck()){loads.remove(at);return;}
        var prev=seat.previous();var target=seat.motionTarget();
        var moving=seat.occupiedMoving()&&prev!=null&&prev.distManhattan(target)==1;
        var load=moving?PressSideClearance.Load.at(at,hop(prev,target),seat.authoritativeProgress())
                :PressSideClearance.Load.at(at,target,PressBedRoute.STOCK_Y);
        loads.put(at,load);
    }

    private static void rememberDie(ServerLevel l,Map<BlockPos,PressSideClearance.Load> loads,BlockPos die){
        if(TransportBlockEntity.present(l,die) instanceof PressBayEntity b&&b.visibleCount()>0)
            loads.put(die,PressSideClearance.Load.at(die,die,PressBedRoute.STOCK_Y));
    }

    /// A parcel is either on its owner, or at most one adjacent step away.
    /// Each window only samples the 4-by-3 (or 3-by-4) neighboring positions;
    /// true boxes still decide overlap, including the outside of an elbow.
    static List<PressSideClearance.Load> nearby(Map<BlockPos,PressSideClearance.Load> loads,
                                               PressSideClearance.Hop step){
        if(loads.isEmpty())return List.of();
        var a=step.from();var b=step.to();
        var p=new BlockPos.MutableBlockPos();
        var close=new ArrayList<PressSideClearance.Load>();
        for(int x=Math.min(a.getX(),b.getX())-1;x<=Math.max(a.getX(),b.getX())+1;x++)
            for(int z=Math.min(a.getZ(),b.getZ())-1;z<=Math.max(a.getZ(),b.getZ())+1;z++){
                var load=loads.get(p.set(x,a.getY(),z));
                if(load!=null)close.add(load);
            }
        return close;
    }

    private Iterable<PressSideClearance.Load> slideBlockers(Live live,PressBedSeat seat,PressSideClearance.Hop step,
                                                              @Nullable PressBayEntity die){
        var actual=nearby(live.loads(),step);
        var source=step.from();
        if(die==null||!die.finished()||die.visibleCount()>=die.job().count()
                ||!seat.shown(seat.movingSlot()).is(die.job().product()))return actual;
        var eject=plan.ejects().get(source);
        if(eject==null||!eject.throat().at().equals(seat.getBlockPos()))return actual;
        // The die actually made a stack. The upper piece has already changed
        // ownership into this exact throat; its own lower pieces stay on
        // the die. Only that source stack may overlap the departing upper
        // piece, never a different parcel crossing or entering the station.
        return actual.stream().filter(load->!load.owner().equals(source)).toList();
    }

    private @Nullable ResourceHandler<ItemResource> incoming(ServerLevel l,PressBedSeat seat,BlockPos from){
        var target=intakeDies.get(seat.getBlockPos());
        if(target==null)return seat.receiver(from,STEP);
        return TransportBlockEntity.present(l,target) instanceof PressBayEntity die
                ?seat.receiver(from,STEP,die.job().lot()):null;
    }

    private static @Nullable PressBedSeat present(ServerLevel l,BlockPos at) {
        if(!(TransportBlockEntity.present(l,at) instanceof PressBedSeat seat)||seat.isRemoved()||seat.getLevel()!=l)return null;
        var block=PowerCableBlock.loaded(l,at);
        return block==seat.getBlockState()&&block.getValueOrElse(PressBedTransferBlock.FITTED,false)?seat:null;
    }

    private static @Nullable ResourceHandler<ItemResource> external(ServerLevel l,PressBedRoute.Seat at) {
        var adjacent=at.outside();
        if(!TransportBlockEntity.available(l,adjacent))return null;
        var side=at.outward().getOpposite();
        var port=l.getCapability(Capabilities.Item.BLOCK,adjacent,side);
        return port!=null?port:BeltPortTransfer.at(l,adjacent,side,at.flow()==PressBedRoute.Flow.OUT);
    }
    private static PressSideClearance.Hop hop(BlockPos a,BlockPos b){return new PressSideClearance.Hop(a,b);}
    private static boolean move(@Nullable ResourceHandler<ItemResource> src,@Nullable ResourceHandler<ItemResource> dest){
        if(src==null||dest==null||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        for(int i=0;i<src.size();i++){
            var item=src.getResource(i);
            if(item.isEmpty())continue;
            for(int j=0;j<dest.size();j++)try(var tx=Transaction.openRoot()){
                if(src.extract(i,item,1,tx)==1&&dest.insert(j,item,1,tx)==1){
                    tx.commit();return true;
                }
            }
        }
        return false;
    }
}
