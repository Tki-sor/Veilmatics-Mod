package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.PressBayEntity.Phase;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Physical crosshead service for one arranged portal. The inputs and finished
/// items are never copied into this ledger: each die keeps the actual parcel.
final class PortalPressRun {
    interface Material {
        void receive(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity die);

        boolean discharge(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity die);
        default boolean canStart(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity die){
            return true;
        }
        default boolean clear(ServerLevel level,BlockPos die){return true;}
    }
    static final Material DIRECT=new Material(){
        @Override public void receive(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity die){
            die.load(level,shape);
        }
        @Override public boolean canStart(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity die){
            return die.deliver(level,shape,false);
        }
        @Override public boolean discharge(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity die){
            return die.deliver(level,shape,true);
        }
    };

    /// The physical pressing geometry is frozen for a bought stroke. External
    /// port layout is deliberately not a member; it can be changed when parked.
    private record Stance(BlockPos left,BlockPos right,BlockPos floorLeft,BlockPos floorRight,int facing,
                          List<PressPortalSketch.Seat> fittings,List<BlockPos> rear) {
        static Stance of(PortalPressPlan.Bridge bridge){
            return new Stance(bridge.leftCrown(),bridge.rightCrown(),bridge.leftFoot(),bridge.rightFoot(),
                bridge.front().get3DDataValue(),fittings(bridge),bearing(bridge));
        }
        static List<BlockPos> bearing(PortalPressPlan.Bridge bridge){
            // A player's rear pier locations are load-bearing even at an
            // unchanged width. Canonical order also survives a fresh survey.
            return bridge.rear().stream().map(BlockPos::immutable).distinct()
                .sorted(java.util.Comparator.comparingLong(BlockPos::asLong)).toList();
        }
        static List<PressPortalSketch.Seat> fittings(PortalPressPlan.Bridge bridge){
            return bridge.stations().stream().map(b->new PressPortalSketch.Seat(b.die(),b.ram())).toList();
        }
        void save(ValueOutput out){
            out.putLong("press_left",left.asLong());out.putLong("press_right",right.asLong());
            out.putLong("press_base_left",floorLeft.asLong());out.putLong("press_base_right",floorRight.asLong());
            out.putInt("press_front",facing);
            int[] installed=new int[fittings.size()*4];int i=0;
            for(var seat:fittings){
                long bed=seat.die().asLong(),ram=seat.ram().asLong();
                installed[i++]=(int)(bed>>>32);installed[i++]=(int)bed;
                installed[i++]=(int)(ram>>>32);installed[i++]=(int)ram;
            }
            out.putIntArray("press_engaged_fittings",installed);
            int[] support=new int[rear.size()*2];i=0;
            for(var pos:rear){
                long stamp=pos.asLong();support[i++]=(int)(stamp>>>32);support[i++]=(int)stamp;
            }
            out.putIntArray("press_engaged_rear",support);
        }
        static @Nullable Stance load(ValueInput in){
            if(in.getIntOr("press_front",-1)<0)return null;
            var installed=in.getIntArray("press_engaged_fittings").orElseGet(()->new int[0]);
            if(installed.length<4||installed.length%4!=0||installed.length>PortalPressPlan.MAX_DIES*4)return null;
            var fittings=new ArrayList<PressPortalSketch.Seat>();
            for(int i=0;i<installed.length;i+=4){
                long bed=(long)installed[i]<<32|(installed[i+1]&0xffffffffL);
                long ram=(long)installed[i+2]<<32|(installed[i+3]&0xffffffffL);
                fittings.add(new PressPortalSketch.Seat(BlockPos.of(bed),BlockPos.of(ram)));
            }
            var data=in.getIntArray("press_engaged_rear").orElseGet(()->new int[0]);
            if(data.length%2!=0||data.length>2*VoxelPlant.PART_LIMIT)return null;
            var rear=new ArrayList<BlockPos>();
            for(int i=0;i<data.length;i+=2)
                rear.add(BlockPos.of((long)data[i]<<32|(data[i+1]&0xffffffffL)));
            return new Stance(BlockPos.of(in.getLongOr("press_left",0)),BlockPos.of(in.getLongOr("press_right",0)),
                BlockPos.of(in.getLongOr("press_base_left",0)),BlockPos.of(in.getLongOr("press_base_right",0)),
                in.getIntOr("press_front",-1),List.copyOf(fittings),List.copyOf(rear));
        }
    }

    private PortalPressCycle stroke=new PortalPressCycle();
    private final PressCrossbarDrive drive=new PressCrossbarDrive();
    private @Nullable Stance engaged;
    private PortalPressPlan.@Nullable Bridge captured;
    private PortalPressPlan.@Nullable Bridge checked;
    private @Nullable PortalPressChunkGate chunkGate;
    private PlantEnvelope.@Nullable Plan occupied;
    private Map<BlockPos,PressDieWork> fittedTools=Map.of();
    private Map<BlockPos,Long> enrolledIdentity=Map.of();
    private final HashSet<BlockPos> removedDies=new HashSet<>();
    private long serial,done,pressed,stockAt=-1;
    private PressCrossbarDrive.@Nullable Shaft physicalShaft,strokeShaft;
    private PressCrossbarDrive.@Nullable Grid physicalGrid;
    private boolean dirty,visibleShaft,formedStock;
    // These are only results of the actual workspace checks. A reloaded
    // machine will sample them again before blaming a specific cell.
    private PlantEnvelope.@Nullable Conflict blockage;
    private @Nullable BlockPos busyMouth;
    private @Nullable BlockPos waitingProduct;

    boolean working(){return stroke.active();}
    boolean holdingDamagedStroke(){return stroke.active()&&!removedDies.isEmpty();}
    boolean seenWork(){return working()||done>0;}
    boolean urgent(){
        return stroke.phase()==PortalPressCycle.Phase.MOVING||stroke.phase()==PortalPressCycle.Phase.ARMED||
               stroke.phase()==PortalPressCycle.Phase.RETREATING;
    }
    PressPortalSketch.Motion motion(PortalPressPlan.Bridge bridge){
        int owns=0,tools=0;
        for(int i=0;i<bridge.stations().size();i++){
            var at=bridge.stations().get(i).die();
            if(!removedDies.contains(at)&&stroke.dies().stream().anyMatch(lot->lot.position().equals(at)))owns|=1<<i;
            if(fittedTools.get(at)==PressDieWork.CROWN)tools|=1<<i;
        }
        var shaft=visibleShaft?physicalShaft:null;
        var grid=physicalGrid;
        return new PressPortalSketch.Motion(bridge.link(),stroke.pose(),owns,tools,
            shaft!=null?shaft.fitting():grid!=null?grid.inlet():null,
            shaft!=null?shaft.outward():grid!=null?grid.outward():null,
            shaft!=null,drive.rotor());
    }
    void unseated(long now){
        if(stroke.holdChanged(now))dirty=true;
    }
    boolean owns(BlockPos bed,long token){
        return stroke.token()==token&&stroke.active()&&stroke.dies().stream().anyMatch(d->d.position().equals(bed));
    }
    boolean recordDieRemoval(BlockPos bed,long token,long now){
        if(!owns(bed,token)||!removedDies.add(bed.immutable()))return false;
        stroke.holdChanged(now);dirty=true;return true;
    }
    PortalPressCycle.Pose pose(){return stroke.pose();}
    /// Pure construction/inspection choice. The bound seat continues to
    /// name the accepted stroke even while it has no drawable fitting.
    PressCrossbarDrive.@Nullable Shaft constructionDrive(){return stroke.active()?strokeShaft:physicalShaft;}
    boolean usesShaft(BlockPos fitting,net.minecraft.core.Direction outward){
        return physicalShaft!=null&&physicalShaft.fitting().equals(fitting)&&physicalShaft.outward()==outward;
    }
    @Nullable Component repairReadout(ServerLevel level){
        if(stroke.phase()!=PortalPressCycle.Phase.CHANGED||!holdingDamagedStroke())return null;
        // Only check the few actual enrolled beds, never a whole frame. An
        // unloaded original station or a not-yet-ticking entity is not empty.
        for(var enrolled:stroke.dies()){
            var at=enrolled.position();
            if(!removedDies.contains(at)||!TransportBlockEntity.available(level,at))continue;
            var state=PowerCableBlock.loaded(level,at);
            if(state==null)continue;
            if(state.getBlock() instanceof PressHallBed&&
                    (!(TransportBlockEntity.present(level,at) instanceof PressBayEntity bed)||
                        bed.portalCohort()==0&&bed.stockKind()==0))continue;
            return Component.translatable("status.veilmatics.portal_press.refit_die_at",
                    at.getX(),at.getY(),at.getZ());
        }
        return null;
    }
    private boolean originalShaftMissing(){
        return strokeShaft!=null&&!strokeShaft.equals(physicalShaft);
    }
    Component readout(ServerLevel level){
        if(!originalShaftMissing()){
            var fitting=repairReadout(level);if(fitting!=null)return fitting;
        }
        return readout();
    }
    Component readout(){
        final var key="status.veilmatics.portal_press.";
        if(stroke.phase()==PortalPressCycle.Phase.OBSTRUCTED){
            if(blockage!=null){
                var p=blockage.pos();
                return Component.translatable(key+switch(blockage.reason()){
                    case OFFLINE,OUTSIDE->"unloaded";
                    case MISSING_BODY->"altered";
                    case OBSTRUCTED->"clear";
                    case OCCUPIED->"occupied";
                },p.getX(),p.getY(),p.getZ());
            }
            if(busyMouth!=null)return Component.translatable(key+"handoff",
                busyMouth.getX(),busyMouth.getY(),busyMouth.getZ());
            return Component.translatable(key+"check_space");
        }
        if(!stroke.active()&&waitingProduct!=null)return Component.translatable(key+"hold_product",
            waitingProduct.getX(),waitingProduct.getY(),waitingProduct.getZ());
        if(stroke.phase()==PortalPressCycle.Phase.CHANGED&&originalShaftMissing()&&strokeShaft!=null){
            var p=strokeShaft.fitting();
            var side=Component.translatable("hud.veilmatics."+strokeShaft.outward().getSerializedName());
            return Component.translatable(key+"restore_shaft",p.getX(),p.getY(),p.getZ(),side);
        }
        return switch(stroke.phase()){
            case MOVING,ARMED->Component.translatable(key+
                (stroke.phase()==PortalPressCycle.Phase.MOVING?"working":"await_window"),stroke.paid(),stroke.total());
            case CHANGED->Component.translatable(key+(removedDies.isEmpty()?"changed":"refit_before_return"));
            case RETREATING->Component.translatable(key+"returning_without_new_work");
            case STOPPED->Component.translatable(key+"stop");
            case STARVED->Component.translatable(key+"power");
            case OFFLINE->Component.translatable(key+"inactive_support");
            case PARKED,SAFE_TOP->Component.translatable(key+"ready");
            case OBSTRUCTED->throw new IllegalStateException("Obstruction not handled");
        };
    }
    List<PortalPressCycle.Die> enrolled(){return stroke.dies();}
    PressCrossbarDrive.@Nullable Shaft selectedShaft(){return constructionDrive();}
    /// A merely queued billet has not paid for a motion. Once there is
    /// actual drive credit, or a paid interval, recovery must keep its load
    /// path. A same-stance restoration is not a reconstruction conflict.
    @Nullable BlockPos rebuildConflict(BlockPos link,PortalPressPlan.@Nullable Bridge proposed){
        if(!stroke.active()||stroke.paid()==0&&drive.creditJ()==0)return null;
        if(proposed==null||engaged==null||engaged.facing()!=proposed.front().get3DDataValue())return link;
        if(!engaged.left().equals(proposed.leftCrown()))return engaged.left();
        if(!engaged.right().equals(proposed.rightCrown()))return engaged.right();
        if(!engaged.floorLeft().equals(proposed.leftFoot()))return engaged.floorLeft();
        if(!engaged.floorRight().equals(proposed.rightFoot()))return engaged.floorRight();
        if(strokeShaft!=null&&proposed.drives().stream().noneMatch(d->
            d.port().equals(strokeShaft.fitting())&&d.shaftFace()==strokeShaft.outward()))return strokeShaft.fitting();
        var support=Stance.bearing(proposed);
        if(!engaged.rear().equals(support)){
            for(var at:engaged.rear())if(!support.contains(at))return at;
            for(var at:support)if(!engaged.rear().contains(at))return at;
        }
        var newFittings=Stance.fittings(proposed);
        for(var seat:engaged.fittings())if(!newFittings.contains(seat))return seat.die();
        for(var seat:newFittings)if(!engaged.fittings().contains(seat))return seat.die();
        for(var die:stroke.dies())if(proposed.stations().stream().noneMatch(b->
            b.die().equals(die.position())&&die.joules()==die.job().workJ(b.span())))return die.position();
        return null;
    }
    long actualJ(){return Math.min(Long.MAX_VALUE-drive.actualShaftJ(),drive.actualGridJ())+drive.actualShaftJ();}
    long strokes(){return done;}
    long pieces(){return pressed;}
    boolean dirty(){
        boolean value=dirty;dirty=false;return value;
    }

    boolean structureActive(ServerLevel level,PortalPressPlan.Bridge bridge){
        if(checked!=bridge||chunkGate==null){checked=bridge;chunkGate=new PortalPressChunkGate(bridge);}
        return chunkGate.active(part->MechanicalPressBlock.active(level,part));
    }

    void tick(ServerLevel l,BlockPos cabinet,VoxelPlant.Snapshot shape,PortalPressPlan.Bridge bridge,
              PressCrossbarDrive.@Nullable Grid grid,Material transfer){
        if(bridge.stations().size()>PortalPressPlan.MAX_DIES){unseated(l.getGameTime());return;}
        if(!structureActive(l,bridge)){
            if(stroke.holdOffline(l.getGameTime())){
                dirty=true;
                for(var die:stroke.dies())if(MechanicalPressBlock.active(l,die.position()))
                    if(TransportBlockEntity.present(l,die.position()) instanceof PressBayEntity bed)bed.phase(Phase.OFFLINE);
            }
            return;
        }
        var activeDies=new HashMap<BlockPos,PressBayEntity>();
        var tools=new HashMap<BlockPos,PressDieWork>();
        for(var b:bridge.stations()){
            if(!(TransportBlockEntity.present(l,b.die()) instanceof PressBayEntity bed))continue;
            bed.crosshead(true,bridge.span());
            activeDies.put(b.die(),bed);tools.put(b.die(),bed.job());
        }
        if(captured!=bridge||!fittedTools.equals(tools)){
            captured=bridge;fittedTools=Map.copyOf(tools);occupied=bridge.clearance(shape,fittedTools);
        }

        var previous=physicalShaft;
        var direct=skinDrive(l,bridge);
        boolean shaftConnected=PressCrossbarDrive.coupled(l,direct,null);
        boolean show=direct!=null;
        if(show!=visibleShaft||!Objects.equals(previous,direct))dirty=true;
        physicalShaft=direct;visibleShaft=show;
        physicalGrid=probeGrid(grid,shaftConnected,show)&&PressCrossbarDrive.coupled(l,null,grid)?grid:null;
        boolean connected=shaftConnected||physicalGrid!=null;
        if(!stroke.active()){
            boolean outstanding=false;
            waitingProduct=null;
            for(var station:bridge.stations()){
                var bed=activeDies.get(station.die());
                if(bed==null||!bed.finished())continue;
                transfer.discharge(l,shape,station,bed);
                if(bed.finished()){
                    bed.phase(Phase.BLOCKED);outstanding=true;
                    if(waitingProduct==null)waitingProduct=station.die();
                }
            }
            if(outstanding||l.hasNeighborSignal(cabinet)||l.hasNeighborSignal(bridge.link())||!connected)return;
            start(l,cabinet,shape,bridge,transfer,activeDies);
            if(stroke.active())strokeShaft=direct;
        }
        if(!stroke.active()||!(TransportBlockEntity.present(l,cabinet) instanceof PressHallCabinet))return;

        // The original powered seat is structural for an accepted stroke.
        // Losing upstream pressure alone does not change that seat.
        boolean sameFrame=engaged!=null&&engaged.equals(Stance.of(bridge));
        if(sameFrame)noticeRebuiltDie(l.getGameTime(),activeDies);
        boolean present=sameFrame&&(strokeShaft==null||strokeShaft.equals(direct))
            &&sameOwnedDies(bridge.span(),activeDies,cabinet);
        // A newly surveyed bridge can take over a billet that has not yet
        // bought or exerted any force. Partly funded windows also stay bound.
        if((!present||!removedDies.isEmpty())&&releaseUnpaidAfterRebuild(l,cabinet))return;
        if(present&&!removedDies.isEmpty()&&stroke.beginRetreat(l.getGameTime()))dirty=true;
        boolean enabled=!l.hasNeighborSignal(cabinet)&&!l.hasNeighborSignal(bridge.link());
        if(enabled)for(var d:stroke.dies())if(l.hasNeighborSignal(d.position())){enabled=false;break;}
        var before=stroke.pose();long spend=actualJ();
        int lossesAtStart=removedDies.size();

        if(before.measuredAt()!=l.getGameTime()){blockage=null;busyMouth=null;}
        stroke.tick(l.getGameTime(),present,enabled,
            (from,to)->{
                for(var bed:bridge.stations())if(!transfer.clear(l,bed.die())){
                    busyMouth=bed.die();return false;
                }
                // An actually fitted wheel also turns if the same camshaft
                // is powered by the grid. Never waive its real sweep merely
                // because its external mechanical source was disconnected.
                if(direct!=null){
                    var obstacle=drive.wheelInterference(l,shape,direct,PortalPressArtSample.wheel(bridge));
                    if(obstacle!=null){blockage=obstacle;return false;}
                }
                return moveClear(l,bridge,from,to);
            },
            new PortalPressCycle.Drive(){
            @Override public boolean connected(){return connected;}
            @Override public boolean buy(long cohort,int need){return drive.request(l,cohort,need,direct,grid,true).advance();}
        });
        var after=stroke.pose();
        if(before.elapsed()!=after.elapsed()||before.workAfter()!=after.workAfter()
            ||before.phase()!=after.phase()||spend!=actualJ())dirty=true;
        if(before.phase()!=after.phase())
            for(var selected:stroke.dies()){
                var bed=activeDies.get(selected.position());
                if(bed!=null)bed.phase(status(after.phase()));
            }
        // A real capability may synchronously remove stock during a paid
        // invocation. Recheck the physical event before settling any mold.
        if(removedDies.size()!=lossesAtStart){unseated(l.getGameTime());return;}
        if(removedDies.isEmpty()&&!formedStock&&stroke.reachedBottom()&&present)form(cabinet,activeDies);
        if(stroke.safeTop()&&present)complete(cabinet,activeDies);
    }

    /// An already connected, visible shaft establishes physical continuity
    /// and supplies the pictured fitting. Do not inspect the other network
    /// just to discard its picture. The real purchase always rechecks both
    /// configured inputs, and a lost shaft immediately inspects the grid.
    static boolean probeGrid(PressCrossbarDrive.@Nullable Grid grid,boolean shaftConnected,boolean shaftShown){
        return grid!=null&&!(shaftConnected&&shaftShown);
    }

    private static Phase status(PortalPressCycle.Phase p){
        return switch(p){
            case STARVED->Phase.STARVED;
            case OBSTRUCTED->Phase.OBSTRUCTION;
            case CHANGED->Phase.CHANGED;
            case STOPPED->Phase.STOPPED;
            case OFFLINE->Phase.OFFLINE;
            case PARKED,ARMED,SAFE_TOP->Phase.QUEUED;
            case MOVING,RETREATING->Phase.WORKING;
        };
    }
    private boolean moveClear(ServerLevel l,PortalPressPlan.Bridge bridge,double from,double to){
        if(occupied==null)return false;
        for(var moved:bridge.motionStepSweeps(from,to,fittedTools)){
            var obstacle=occupied.checkActive(l,moved.id(),moved.box());
            if(obstacle!=null){blockage=obstacle;return false;}
        }
        return true;
    }
    private void start(ServerLevel l,BlockPos cabinet,VoxelPlant.Snapshot shape,PortalPressPlan.Bridge bridge,
                       Material transfer,Map<BlockPos,PressBayEntity> activeDies){
        if(serial==Long.MAX_VALUE)serial=0;
        long issued=serial+1;
        var ready=new ArrayList<PortalPressCycle.Die>();
        for(var station:bridge.stations()){
            var die=activeDies.get(station.die());
            if(die==null||l.hasNeighborSignal(station.die()))continue;
            var tool=die.job();
            if(!tool.fits(bridge.span())){die.phase(Phase.SHORT_STROKE);continue;}
            if(!transfer.canStart(l,shape,station,die)){die.phase(Phase.BLOCKED);continue;}
            if(die.stockKind()==0)transfer.receive(l,shape,station,die);
            if(die.eligibleForPortal())ready.add(new PortalPressCycle.Die(station.die(),tool,tool.workJ(bridge.span())));
        }
        if(ready.isEmpty()){stockAt=-1;return;}
        if(stockAt<0)stockAt=l.getGameTime();
        // An assembled second seat gets a single common power window to
        // settle a staggered feed. It cannot hold an otherwise ready run
        // forever, and never takes part without real work on its own die.
        if(ready.size()<bridge.stations().size()&&l.getGameTime()-stockAt<PortalPressCycle.WINDOW)return;
        for(var physical:bridge.stations())if(!transfer.clear(l,physical.die()))return;
        var works=new ArrayList<PortalPressCycle.Die>();
        for(var local:ready)if(activeDies.get(local.position()).bindPortal(cabinet,issued,local.job()))works.add(local);
        if(TransportBlockEntity.present(l,cabinet) instanceof PressHallCabinet&&stroke.begin(issued,bridge.span(),works)){
            var stamps=new HashMap<BlockPos,Long>();
            for(var lot:works)stamps.put(lot.position(),activeDies.get(lot.position()).portalIdentity());
            enrolledIdentity=Map.copyOf(stamps);removedDies.clear();
            serial=issued;engaged=Stance.of(bridge);stockAt=-1;dirty=true;return;
        }
        for(var d:works)activeDies.get(d.position()).releasePortal(cabinet,issued);
    }
    private boolean releaseUnpaidAfterRebuild(ServerLevel l,BlockPos owner){
        if(!stroke.active()||stroke.paid()!=0||drive.creditJ()!=0)return false;
        var seats=stroke.dies();
        for(var d:seats)if(!TransportBlockEntity.available(l,d.position()))return false;
        long batch=stroke.token();
        if(!stroke.withdrawUnstarted(drive.creditJ()))return false;
        for(var d:seats)if(TransportBlockEntity.present(l,d.position()) instanceof PressBayEntity bed)
            bed.releasePortal(owner,batch);
        forgetBatch();
        return true;
    }

    /// If the cabinet was not available when an actual bed was removed, a
    /// *present, new, empty* entity at the same real fitting can prove its
    /// replacement. A missing block entity or chunk proves nothing.
    private void noticeRebuiltDie(long now,Map<BlockPos,PressBayEntity> beds){
        for(var die:stroke.dies()){
            var at=die.position();var bed=beds.get(at);long old=enrolledIdentity.getOrDefault(at,0L);
            if(old!=0&&bed!=null&&!bed.isRemoved()&&bed.portalIdentity()!=old&&
                    bed.portalCohort()==0&&bed.stockKind()==0)recordDieRemoval(at,stroke.token(),now);
        }
    }

    private boolean sameOwnedDies(int span,Map<BlockPos,PressBayEntity> beds,BlockPos owner){
        for(var d:stroke.dies()){
            var bed=beds.get(d.position());
            if(bed==null||bed.isRemoved()||d.joules()!=d.job().workJ(span))return false;
            if(removedDies.contains(d.position())){
                // Require the actual former die fitting to be restored as
                // an empty seat. The replacement never inherits the ticket.
                if(bed.portalCohort()!=0||bed.stockKind()!=0)return false;
            }else if(!bed.matchesPortal(owner,stroke.token(),d.job(),formedStock))return false;
        }
        return true;
    }
    private void form(BlockPos owner,Map<BlockPos,PressBayEntity> beds){
        // The original stance and every piece of real stock passed this tick.
        // Nothing runs a resource transaction between these owned writes.
        for(var d:stroke.dies()){
            beds.get(d.position()).formPortal(owner,stroke.token(),d.job());
            pressed=plus(pressed,d.job().count());
        }
        // Keep material ownership distinct from the geometric dead center:
        // even a synchronous real removal at that edge cannot counterfeit
        // an output or make us expect a product that was never formed.
        formedStock=true;dirty=true;
        for(var d:stroke.dies())beds.get(d.position()).syncPortalStock();
    }
    private void complete(BlockPos owner,Map<BlockPos,PressBayEntity> beds){
        long completed=stroke.token();
        boolean formed=formedStock,retreated=stroke.retreating();
        for(var d:stroke.dies()){
            if(removedDies.contains(d.position()))continue;
            var bed=beds.get(d.position());
            if(formed)bed.finishPortal(owner,completed,d.job());
            else if(retreated)bed.releasePortal(owner,completed);
        }
        if(formed)done=plus(done,1);
        if(retreated)drive.abandon(completed);
        stroke.retire();forgetBatch();
    }
    private void forgetBatch(){
        engaged=null;strokeShaft=null;stockAt=-1;formedStock=false;
        enrolledIdentity=Map.of();removedDies.clear();dirty=true;
    }
    private static long plus(long j,int more){return j>=Long.MAX_VALUE-more?Long.MAX_VALUE:j+more;}
    private PressCrossbarDrive.@Nullable Shaft skinDrive(ServerLevel l,PortalPressPlan.Bridge bridge){
        var sides=bridge.drives().stream().map(q->new PressCrossbarDrive.Shaft(q.port(),q.shaftFace())).toList();
        if(!stroke.active())return PressCrossbarDrive.select(l,sides,physicalShaft,false);
        // Do not use the visible drive as the binding: the old wheel stops
        // being visible immediately on removal, but that cannot permit any
        // other actual fitting to take over the accepted stroke.
        return strokeShaft==null?null:PressCrossbarDrive.select(l,sides,strokeShaft,true);
    }
    void save(ValueOutput out){
        out.putLong("press_cohort_serial",serial);out.putLong("press_completed_common",done);out.putLong("press_completed_stock",pressed);

        if(engaged!=null)engaged.save(out.child("press_engaged_shape"));
        if(physicalShaft!=null){
            out.putLong("press_active_shaft",physicalShaft.fitting().asLong());
            out.putInt("press_active_shaft_face",physicalShaft.outward().get3DDataValue());
            out.putBoolean("press_drive_fitted",visibleShaft);
        }
        if(strokeShaft!=null){
            out.putLong("press_stroke_shaft",strokeShaft.fitting().asLong());
            out.putInt("press_stroke_shaft_face",strokeShaft.outward().get3DDataValue());
        }
        if(stroke.active()){
            out.putBoolean("press_formed_stock",formedStock);
            int i=0,removed=0;
            for(var die:stroke.dies()){
                var key=die.position();
                out.putLong("press_die_identity_"+i,enrolledIdentity.getOrDefault(key,0L));
                if(removedDies.contains(key))removed|=1<<i;
                i++;
            }
            out.putInt("press_actually_removed_dies",removed);
        }
        stroke.save(out.child("press_common_motion"));drive.save(out.child("press_crossbar_drive"));
    }
    static PortalPressRun load(ValueInput in){
        var run=new PortalPressRun();
        run.serial=Math.max(0,in.getLongOr("press_cohort_serial",0));run.done=Math.max(0,in.getLongOr("press_completed_common",0));
        run.pressed=Math.max(0,in.getLongOr("press_completed_stock",0));

        run.engaged=in.child("press_engaged_shape").map(Stance::load).orElse(null);
        int face=in.getIntOr("press_active_shaft_face",-1);
        if(face>=0&&face<6)run.physicalShaft=in.getLong("press_active_shaft")
                .map(pos->new PressCrossbarDrive.Shaft(BlockPos.of(pos),net.minecraft.core.Direction.from3DDataValue(face))).orElse(null);
        run.visibleShaft=run.physicalShaft!=null&&in.getBooleanOr("press_drive_fitted",false);
        run.stroke=in.child("press_common_motion").map(PortalPressCycle::load).orElseGet(PortalPressCycle::new);
        if(run.stroke.active()){
            run.formedStock=in.getBooleanOr("press_formed_stock",run.stroke.reachedBottom());
            var stamps=new HashMap<BlockPos,Long>();int i=0,removed=in.getIntOr("press_actually_removed_dies",0);
            for(var die:run.stroke.dies()){
                var at=die.position();
                stamps.put(at,in.getLongOr("press_die_identity_"+i,0));
                if((removed&(1<<i))!=0)run.removedDies.add(at);
                i++;
            }
            run.enrolledIdentity=Map.copyOf(stamps);
        }
        int lockedFace=in.getIntOr("press_stroke_shaft_face",-1);
        if(run.stroke.active()&&lockedFace>=0&&lockedFace<6)
            run.strokeShaft=in.getLong("press_stroke_shaft")
                    .map(pos->new PressCrossbarDrive.Shaft(BlockPos.of(pos),net.minecraft.core.Direction.from3DDataValue(lockedFace))).orElse(null);
        else if(run.stroke.active()&&run.visibleShaft)run.strokeShaft=run.physicalShaft;
        in.child("press_crossbar_drive").ifPresent(run.drive::load);
        return run;
    }
}
