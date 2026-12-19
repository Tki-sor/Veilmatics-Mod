package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;

import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import io.github.tki_sor.veilmatics.server.ModuleRule.Cost;
import io.github.tki_sor.veilmatics.server.ModuleRule.Source;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import io.github.tki_sor.veilmatics.server.ModuleRule.Site;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jspecify.annotations.Nullable;

/// A short-lived, server-thread evaluation at one proposed site. The rule
/// sees the whole drawing (including neighbours not placed yet) during
/// both passes. A preview keeps no chunk tickets and never writes a block.
final class ModulePlacement implements ModuleRule.Draft {
    record Mark(BlockPos pos, BlockState state, ModuleIssue issue, int pending, int joined, int conflict, boolean kept) {}
    private record Member(Part part, Site site) {}
    private record Kept(@Nullable BlockEntity owner) {}
    private record PressCheck(Supplier<PlantEnvelope.@Nullable Plan> envelope,
                              Function<BlockPos,@Nullable BlockState> proposed) {
        PressCheck(PlantEnvelope.Plan fixed,Function<BlockPos,@Nullable BlockState> proposed) {
            this(()->fixed,proposed);
        }
    }

    private final ServerPlayer worker;
    private final ServerLevel level;
    private final Map<BlockPos, Member> members = new LinkedHashMap<>();
    private final Map<BlockPos, Kept> retained = new LinkedHashMap<>();
    private final @Nullable BlockPos existingCore;
    final List<Cost> purchase;
    final List<Mark> marks;
    final ModuleDrawing drawing;
    final ModuleStock stock;
    final BlockPos pin;
    ModuleIssue issue = CLEAR;
    BlockPos problem;
    private final List<Site> servicePlan;
    private final Map<BlockPos,Integer> shorts;
    private boolean closed;
    private final List<BlockPos> freightTravel;
    private record HeldPress(BlockPos cabinet,PortalPressPlan projected) {}
    private record PressTravel(List<PressCheck> motion,List<HeldPress> held,List<Refused> fitFaults) {}
    private final PressTravel pressTravel;
    private final List<PlantEnvelope.Plan> wetTravel;

    ModulePlacement(ServerPlayer worker, ModuleDrawing drawing, BlockPos pin, Rotation turn) {
        this(worker, drawing, pin, turn, false);
    }

    ModulePlacement(ServerPlayer worker, ModuleDrawing drawing, BlockPos pin, Rotation turn, boolean cases) {
        this.drawing = drawing;
        this.worker = worker;
        this.level = worker.level();
        this.problem = this.pin = pin.immutable();
        if (!ModuleDrawing.nearby(worker, pin)) throw new Refused(RANGE, pin);
        if (!authorised()) throw new Refused(PROTECTED, pin);
        for (var part : drawing.parts) {
            var p = pin.offset(part.offset().rotate(turn));
            if (!ModuleDrawing.nearby(worker, p)) throw new Refused(RANGE, p);
            if (!level.isInWorldBounds(p) || !level.hasChunksAt(p.offset(-1,0,-1), p.offset(1,0,1)))
                throw new Refused(UNLOADED, p);
            if (!ModuleDrawing.accessible(worker, p)) throw new Refused(PROTECTED, p);
            var shell = part.rule().rotate(part.shape(), turn);
            if (shell.getBlock() != part.shape().getBlock()) throw new Refused(UNKNOWN, p);
            var site = new Site(level, p, shell, part.note(), turn, part.turnedPorts(shell, turn), this);
            if (members.putIfAbsent(p, new Member(part, site)) != null) throw new Refused(OBSTRUCTED, p);
        }
        // Compute all collars against the same raw set, not against a mix of
        // half-fitted parts. In particular, liquid caps must be order independent.
        var fitted = new ArrayList<Member>();
        for (var member : members.values()) {
            var site = member.site;
            var state = member.part.rule().place(site);
            if (state.getBlock() != site.state().getBlock()) throw new Refused(UNKNOWN, site.pos());
            if (state != site.state()) fitted.add(new Member(member.part,
                    new Site(level, site.pos(), state, site.note(), turn, site.ports(), this)));
        }
        for (var member : fitted) members.put(member.site.pos(), member);
        var lifts=new ArrayList<BlockPos>();
        for(var m:members.values())if(m.site.state().getBlock() instanceof CanalLift.Core)lifts.add(m.site.pos());
        freightTravel=LockTravelEnvelope.stations(lifts,this::planned);
        existingCore=existingControl();
        if(existingCore!=null){
            for(var member:members.values()){
                var pos=member.site.pos();
                if(sameFitting(member))retained.put(pos,new Kept(level.getBlockEntity(pos)));
            }
            checkFormation(existingCore,true);
        }
        wetTravel=wetClearances();
        purchase=retained.isEmpty()?drawing.bill:missingBill();

        servicePlan = members.values().stream().anyMatch(m -> m.part.rule() instanceof ConduitModules)
                ? members.values().stream().map(Member::site).toList() : List.of();
        pressTravel = pressClearances();
        shorts = LoomBridge.conflicts(level,servicePlan);
        stock = new ModuleStock(worker, purchase, cases);
        var checked = new ArrayList<Mark>(members.size());
        if (stock.missing > 0) issue = STOCK;
        var datum = new ModuleDatum(worker);
        for (var member : members.values()) {
            var mark = inspect(member, datum);
            checked.add(mark);
            if (mark.issue.ordinal() > issue.ordinal()) {
                issue = mark.issue;
                problem = mark.pos;
            }
        }
        var travelFault=LockTravelEnvelope.first(level,freightTravel,this::planned);
        if(travelFault!=null){issue=travelFault.issue;problem=travelFault.where;}
        var pressFault = pressTravelFault();
        if (pressFault != null) { issue = pressFault.issue; problem = pressFault.where; }
        var wetFault=wetFault();
        if(wetFault!=null&&wetFault.issue.ordinal()>=issue.ordinal()){issue=wetFault.issue;problem=wetFault.where;}
        var rollFault=rollFault();
        if(rollFault!=null&&rollFault.issue.ordinal()>=issue.ordinal()){issue=rollFault.issue;problem=rollFault.where;}
        marks = List.copyOf(checked);
    }

    /// Only a captured single machine may extend a plant in place. The
    /// existing controller has to match the one in the plan at its exact address.
    private @Nullable BlockPos existingControl(){
        Member controller=null;
        for(var member:members.values()){
            if(!(member.site.state().getBlock() instanceof VoxelPlantBlock part)
                    ||member.part.note().number(0)!=1)return null;
            if(part.isPlantCore()){
                if(controller!=null)return null;
                controller=member;
            }
        }
        return controller!=null&&sameFitting(controller)?controller.site.pos():null;
    }

    private boolean sameFitting(Member member){
        var site=member.site;
        var live=level.getBlockState(site.pos());
        var rule=member.part.rule();
        if(!live.is(site.state().getBlock())||rule.shell(live)!=rule.shell(site.state()))return false;
        var ports=PortStencil.of(live)==null?null:MachinePorts.resolve(level,site.pos(),live);
        if(!java.util.Objects.equals(ports,site.ports()))return false;
        var observed=rule.read(new Source(level,site.pos(),live,ports,members::containsKey));
        var expected=site.note();
        // In this rule the numeric note is the derived formation flag; an
        // incomplete plant can legally be completed on exactly the same footprint.
        return rule instanceof FactoryModules?observed.ids().equals(expected.ids()):observed.equals(expected);
    }

    private List<Cost> missingBill(){
        var counts=new LinkedHashMap<Item,Integer>();
        for(var member:members.values()){
            if(retained.containsKey(member.site.pos()))continue;
            var part=member.part;
            var material=part.rule().material(part.shape(),part.note());
            if(material!=null)counts.merge(material,1,Math::addExact);
            for(var extra:part.rule().extras(part.shape(),part.note()))
                counts.merge(extra.item(),extra.count(),Math::addExact);
        }
        return counts.entrySet().stream().map(c->new Cost(c.getKey(),c.getValue())).toList();
    }

    private void checkFormation(BlockPos controller,boolean proposed){
        var body=VoxelPlant.preview(controller,p->{
            if(level.isOutsideBuildHeight(p))return Blocks.AIR.defaultBlockState();
            var where=members.get(p);
            if(proposed&&where!=null&&!retained.containsKey(p))return where.site.state();
            return PowerCableBlock.loaded(level,p);
        });
        if(!body.formed()||!controller.equals(body.core())||!body.parts().keySet().containsAll(members.keySet())){
            // Some edits make the proposed press invalid outright (e.g. a
            // third real aligned die). Still explain a known paid conflict
            // before the generic split warning. Incomplete chunk/size data
            // cannot say which existing load path would have changed.
            if(body.phase()!=VoxelPlant.Phase.OFFLINE&&body.phase()!=VoxelPlant.Phase.TOO_LARGE
                    &&TransportBlockEntity.present(level,controller) instanceof PressHallCabinet press){
                var conflict=press.paidRebuildConflict(PortalPressPlan.read(body));
                if(conflict!=null)throw new Refused(PRESS_BUSY,conflict);
            }
            throw new Refused(switch(body.phase()){
                case OFFLINE->UNLOADED;
                case TOO_LARGE->SIZE;
                default->SPLIT;
            },controller);
        }
    }

    /// Match the fitted tower's operating envelope, not its enclosing cuboid.
    /// Lift spindles, docks and rails keep their ordinary rotated block states;
    /// the drawing never reads the cabinet's cargo or its motion journal.
    private PressTravel pressClearances() {
        boolean hasLift = false, hasCrosshead = false;
        for (var fitting : members.values()) if (fitting.site.state().getBlock() instanceof VoxelPlantBlock part) {
            hasLift |= part instanceof PressLiftFitting;
            hasCrosshead |= PortalPressPlan.CROWN_LINK.equals(part.role());
        }
        if (!hasLift && !hasCrosshead) return new PressTravel(List.of(),List.of(),List.of());
        var checks = new ArrayList<PressCheck>();
        var held = new ArrayList<HeldPress>();
        var fitFaults = new ArrayList<Refused>();
        for (var member : members.values()) {
            var center = member.site.pos();
            if (!(member.site.state().getBlock() instanceof PressHallController)) continue;
            var body = VoxelPlant.preview(center,p -> {
                if (level.isOutsideBuildHeight(p)) return Blocks.AIR.defaultBlockState();
                var live = PowerCableBlock.loaded(level,p);
                if (live == null) return null;
                var next = planned(p);
                return next != null && !retained.containsKey(p) ? next : live;
            });
            if (!body.formed() || !center.equals(body.core())) continue;
            try {
                if (hasLift) {
                    var motion = PressTowerLiftPlan.read(body).clearance();
                    if (!motion.spans().isEmpty()) checks.add(new PressCheck(motion,this::planned));
                }
                if (hasCrosshead) {
                    var portal=PortalPressPlan.read(body);
                    if(center.equals(existingCore))held.add(new HeldPress(center,portal));
                    // A partly assembled or old portal marker is not a
                    // complete C press. Use the true bad bearing/guide
                    // coordinate instead of the controller's location.
                    for(var fault:portal.issues())if(members.containsKey(fault.link()))
                        fitFaults.add(new Refused(SUPPORT,fault.pos()));
                    appendPortalClearances(body,portal,checks,fitFaults);
                }
            } catch (IllegalArgumentException oversized) {
                throw new Refused(SIZE,center);
            }
        }
        return new PressTravel(List.copyOf(checks),List.copyOf(held),List.copyOf(fitFaults));
    }

    /// Internal rollers, pushers and each local slide use the same fitted
    /// clearance as runtime. Read only placed/rotated port configuration.
    private void appendPortalClearances(VoxelPlant.Snapshot body,PortalPressPlan portal,
                                        List<PressCheck> checks,List<Refused> fitFaults) {
        var frame=portal.collisionProjection(body,this::planned,at->PowerCableBlock.loaded(level,at));
        var dies = new ArrayList<PressBedRoute.Die>();
        var tools = new LinkedHashMap<BlockPos,PressDieWork>();
        for (var bridge : portal.bridges()) {
            for (var station : bridge.stations()) {
                var die = station.die();
                // A fresh drawing never copies a fitted die item. Existing
                // molds keep their tool, and its actual width must fit.
                if ((!members.containsKey(die) || retained.containsKey(die))
                        && level.getBlockEntity(die) instanceof PressBayEntity installed && installed.hasFormingDie())
                    tools.put(die,PressDieWork.CROWN);
                var ports = plannedPorts(die);
                if (ports == null) ports = MachinePorts.resolve(level,die,body.parts().get(die).state());
                if (ports.type() == PortStencil.HALL_PRESS_BED) {
                    var feed=ports.side(MachinePorts.Role.FEED);
                    var output=ports.side(MachinePorts.Role.PRODUCT);
                    dies.add(new PressBedRoute.Die(die,feed,output));
                    // A loose machine can be built with no outside belt or
                    // deliberate port setting. A saved deliberate connection
                    // cannot be routed through real standing rear steel.
                    var chosen=new PressBedRoute.Die(die,explicitPort(ports,MachinePorts.Role.FEED)?feed:bridge.front(),
                            explicitPort(ports,MachinePorts.Role.PRODUCT)?output:bridge.front());
                    var blocked=PressBedRoute.mouthConflict(bridge,chosen);
                    if(blocked!=null)fitFaults.add(new Refused(CROSSED,blocked.at()));
                }
            }
        }

        var transfer=PressBedDispatch.compile(body,dies);
        Function<BlockPos,@Nullable BlockState> states=at->{
            var next=frame.apply(at);
            var seat=transfer.plan().seats().get(at);
            if(seat==null)return next;
            // A kept part must still actually be there. Never dress a stale
            // blueprint in its place if the player turned or removed it.
            return projectPressTransfer(body,seat,retained.containsKey(at)?null:next,
                    ()->PowerCableBlock.loaded(level,at));
        };
        for(var bridge:portal.bridges()){
            checks.add(new PressCheck(bridge.clearance(body,tools),states));
            var mechanical=bridge.drives().stream().map(port->new PressCrossbarDrive.Shaft(port.port(),port.shaftFace())).toList();
            if(!mechanical.isEmpty())checks.add(new PressCheck(()->{
                PressCrossbarDrive.@Nullable Shaft previous=null;
                boolean locked=false;
                if(body.core()!=null&&TransportBlockEntity.present(level,body.core()) instanceof PressHallCabinet cabinet){
                    var run=cabinet.portal(bridge.link());
                    if(run!=null){previous=run.selectedShaft();locked=run.working();}
                }
                var real=PressCrossbarDrive.constructionWheel(level,mechanical,previous,locked);
                if(real==null)return null;
                return PlantEnvelope.plan(body,PressCrossbarDrive.wheelSweep(real,PortalPressArtSample.wheel(bridge)),List.of());
            },states));
        }
        var motion=transfer.envelope();
        if (!motion.spans().isEmpty()) checks.add(new PressCheck(motion,states));
    }

    /// Use precisely the connected seat the dispatch would dress, not the
    /// loose footprint of a transport part that has actually joined a route.
    static @Nullable BlockState projectPressTransfer(VoxelPlant.Snapshot body,PressBedRoute.Seat seat,
            @Nullable BlockState proposed,Supplier<@Nullable BlockState> loaded){
        var member=body.parts().get(seat.at());
        if(!body.formed()||member==null||!member.role().equals(seat.role()))return proposed;
        var actual=proposed==null?loaded.get():proposed;
        if(actual==null||!(actual.getBlock() instanceof PressBedTransferBlock block)
                ||actual.getBlock()!=member.state().getBlock()||block.shapeChanged(member.state(),actual)
                ||actual.getValue(PressBedTransferBlock.FACING)!=seat.outward())return proposed;
        return PressBedTransferBlock.fitted(VoxelPlant.projected(body,member,actual),seat);
    }

    private static boolean explicitPort(MachinePorts ports,MachinePorts.Role role) {
        return ((ports.overrides() >>> (3*role.ordinal()))&7L)!=0;
    }

    private @Nullable Refused pressTravelFault() {
        for(var keep:pressTravel.held())
            if(TransportBlockEntity.present(level,keep.cabinet()) instanceof PressHallCabinet installed){
                var changed=installed.paidRebuildConflict(keep.projected());
                if(changed!=null)return new Refused(PRESS_BUSY,changed);
            }
        if(!pressTravel.fitFaults().isEmpty())return pressTravel.fitFaults().getFirst();
        if (pressTravel.motion().isEmpty()) return null;
        var attachments = new java.util.HashMap<BlockPos,net.minecraft.world.phys.shapes.VoxelShape>();
        for (var member : members.values()) if (member.part.rule() instanceof ConduitModules)
            attachments.put(member.site.pos(),ConduitModules.sweptServices(member.site));
        for (var plan : pressTravel.motion()) {
            // Refresh only an optional real external drive here, including
            // after placement events and just before touching the stock.
            var motion=plan.envelope().get();
            if(motion==null)continue;
            var found = motion.preview(level,plan.proposed(),attachments);
            if (found.isEmpty()) continue;
            var first = found.getFirst();
            return new Refused(switch (first.reason()) {
                case OFFLINE, OUTSIDE -> UNLOADED;
                case MISSING_BODY, OBSTRUCTED, OCCUPIED -> OBSTRUCTED;
            }, first.pos());
        }
        return null;
    }

    private void verifyPressTravel() {
        var fault = pressTravelFault();
        if (fault != null) throw fault;
    }

    private List<PlantEnvelope.Plan> wetClearances(){
        var trials=new ArrayList<PlantEnvelope.Plan>();
        for(var member:members.values()){
            var site=member.site;
            if(!(site.state().getBlock() instanceof EtchingPart.Head))continue;
            var center=site.pos();
            var body=VoxelPlant.preview(center,p->{
                if(level.isOutsideBuildHeight(p))return Blocks.AIR.defaultBlockState();
                var live=PowerCableBlock.loaded(level,p);
                if(live==null)return null;
                var proposed=planned(p);
                return proposed==null||retained.containsKey(p)?live:proposed;
            });
            if(!body.formed()||!center.equals(body.core()))continue;
            try {
                var plan=EtchGantryClearance.plan(body);
                if(!plan.spans().isEmpty())trials.add(plan);
            }catch(IllegalArgumentException oversized){
                throw new Refused(SIZE,center);
            }
        }
        return List.copyOf(trials);
    }

    private @Nullable Refused wetFault(){
        if(wetTravel.isEmpty())return null;
        var attachments=new java.util.HashMap<BlockPos,net.minecraft.world.phys.shapes.VoxelShape>();
        for(var m:members.values())if(m.part.rule() instanceof ConduitModules)
            attachments.put(m.site.pos(),ConduitModules.sweptServices(m.site));
        for(var path:wetTravel){
            var reports=path.preview(level,this::planned,attachments);
            if(reports.isEmpty())continue;
            var first=reports.getFirst();
            return new Refused(switch(first.reason()){
                case OFFLINE,OUTSIDE->UNLOADED;
                case MISSING_BODY,OBSTRUCTED,OCCUPIED->OBSTRUCTED;
            },first.pos());
        }
        return null;
    }

    /// The derived castings neither cost stock nor get packed into the blueprint.
    /// Quote and commit must agree that every mandatory cell can actually form.
    private @Nullable Refused rollFault(){
        var claimed=new java.util.HashSet<BlockPos>();
        for(var m:members.values()){
            var site=m.site;
            var state=site.state();
            if(!(state.getBlock() instanceof RollStandBlock))continue;
            var p=site.pos();
            var facing=state.getValue(RollStandBlock.FACING);
            var bed=planned(p.below());
            if(bed==null)bed=PowerCableBlock.loaded(level,p.below());
            if(!BeltCrown.goodBed(bed)||!RollStandBlock.fits(state,bed))return new Refused(SUPPORT,p.below());
            var failed=RollCastingBlock.obstruction(level,p,state);
            if(failed!=null)return new Refused(OBSTRUCTED,failed);
            for(int i=1;i<=RollCastingBlock.COUNT;i++){
                var at=p.offset(RollCastingBlock.offset(facing,i));
                var existing=PowerCableBlock.loaded(level,at);
                if(i<=RollCastingBlock.MANDATORY){
                    if(!claimed.add(at)||members.containsKey(at))return new Refused(OBSTRUCTED,at);
                    if(!ModuleDrawing.accessible(worker,at))return new Refused(PROTECTED,at);
                }else if(!members.containsKey(at)&&existing!=null&&existing.isAir()&&!ModuleDrawing.accessible(worker,at))
                    return new Refused(PROTECTED,at);
            }
        }
        return null;
    }

    private void verifyRollClearance(){
        var problem=rollFault();if(problem!=null)throw problem;
    }

    private void verifyWetTravel(){
        var bad=wetFault();if(bad!=null)throw bad;
    }

    private void verifyFreightTravel(){
        var bad=LockTravelEnvelope.first(level,freightTravel,this::planned);if(bad!=null)throw bad;
    }

    private boolean authorised() {
        return worker.level() == level && worker.isAlive() && worker.mayBuild()
                && !worker.isSpectator() && !worker.isSleeping() && worker.containerMenu == worker.inventoryMenu;
    }

    @Override public @Nullable BlockState planned(BlockPos p) {
        var cell = members.get(p);
        return cell == null ? null : cell.site.state();
    }

    @Override public @Nullable MachinePorts plannedPorts(BlockPos p) {
        var cell = members.get(p);
        return cell == null ? null : cell.site.ports();
    }

    @Override public Note plannedNote(BlockPos p) {
        var cell = members.get(p);
        return cell == null ? Note.EMPTY : cell.site.note();
    }

    /// Keep descriptive joints out of the installation state and the price
    /// stamp. Rebuilding a neighbouring fence does not spend or change a part.
    BlockState outline(Mark mark) {
        return StructureModules.braced(mark.state)
                ? StructureModules.diagram(members.get(mark.pos).site) : mark.state;
    }

    private Mark inspect(Member member, ModuleDatum datum) {
        var site = member.site;
        var p = site.pos();
        var rule = member.part.rule();
        var state = site.state();
        int external = ModuleRule.turn(member.part.open(), site.rotation());
        if(retained.containsKey(p))return new Mark(p,state,datum.reaches(p)?CLEAR:RANGE,0,0,0,true);
        if (!free(p, state)) return new Mark(p, state, OBSTRUCTED, external, 0, 0,false);
        var fault = rule.readiness(site);
        if (fault != CLEAR) return new Mark(p, state, fault, external, 0, 0,false);
        int blocked = rule.conflict(site) | shorts.getOrDefault(p,0);
        if (!(rule instanceof WaterModules)) blocked |= WaterModules.terminalConflict(site);
        if (!(rule instanceof PowerModules)) blocked |= PowerModules.terminalConflict(site);
        blocked |= ModuleLinks.conflict(site, ModuleRule.turn(member.part.links(), site.rotation()));
        int joined = ModuleLinks.joined(site, external & ~blocked);
        if (rule instanceof RepeaterModule) joined |= RepeaterModule.joined(site, external & ~blocked);
        if (rule instanceof ConduitModules) joined |= ConduitModules.boundary(site, true) & external & ~blocked;
        var problem = blocked != 0 ? CROSSED : datum.reaches(p) ? CLEAR : RANGE;
        return new Mark(p, state, problem, external & ~(joined | blocked), joined, blocked & 63,false);
    }

    private boolean free(BlockPos p, BlockState state) {
        boolean acceptsSource=false;
        if(state.getBlock() instanceof KelpFarm.Line){
            acceptsSource=KelpFarm.Line.sourceAt(level,p);
            if(state.getValue(KelpFarm.WET)!=acceptsSource)return false;
        }
        if ((!level.isEmptyBlock(p)&&!acceptsSource) || level.getBlockEntity(p) != null
                || !level.isUnobstructed(state, p, CollisionContext.empty())) return false;
        // The upper half of a ramp is air to the block grid but occupied
        // by moving cargo. Reserve it in both directions, at quote *and*
        // commit, just as a hand-drawn belt does in BeltLayout.
        if (ConveyorGeometry.raisedEnd(level.getBlockState(p.below())) != null) return false;
        if (ConveyorGeometry.raisedEnd(state) == null) return true;
        var head = p.above();
        return !members.containsKey(head) && level.isInWorldBounds(head) && level.isEmptyBlock(head);
    }

    private void verifyRetained(ModuleDatum datum){
        for(var entry:retained.entrySet()){
            var p=entry.getKey();
            if(!datum.permitted(p)||level.getBlockEntity(p)!=entry.getValue().owner
                    ||!sameFitting(members.get(p)))throw new Refused(CHANGED,p);
        }
    }

    /// A successful preview is not a reservation. The network handler
    /// constructs a fresh survey before entering this one-shot transaction.
    void build() {
        if (issue != CLEAR) throw new Refused(issue, problem);
        if (closed || !authorised() || !level.getServer().isSameThread()
                || level.captureBlockSnapshots || level.restoringBlockSnapshots) throw new Refused(REFUSED, pin);
        closed = true;
        verifyFreightTravel();
        verifyPressTravel();
        verifyWetTravel();
        verifyRollClearance();
        var before = new ArrayList<BlockSnapshot>(members.size());
        boolean paid = false;
        var datum = new ModuleDatum(worker);
        if(!retained.isEmpty()){
            verifyRetained(datum);
            if(retained.size()==members.size())return;
        }
        try {
            for (var m : members.values()) {
                var site = m.site;
                var p = site.pos();
                if(retained.containsKey(p))continue;
                if (!datum.permitted(p) || !free(p, site.state()))
                    throw new Refused(CHANGED, p);
                if (!ModuleStage.write(level, before, p, site.state()))
                    throw new Refused(REFUSED, p);
            }
            // Only now can a crane sign or a tower collar really test its seat.
            for (var m : members.values()) {
                var site = m.site;
                if(retained.containsKey(site.pos()))continue;
                if (level.getBlockState(site.pos()) != site.state()
                        || !site.state().canSurvive(level, site.pos())) throw new Refused(SUPPORT, site.pos());
            }
            boolean denied = before.size() == 1 ? EventHooks.onBlockPlace(worker, before.getFirst(), Direction.UP)
                    : EventHooks.onMultiBlockPlace(worker, List.copyOf(before), Direction.UP);
            if (denied || !authorised()) throw new Refused(REFUSED, pin);
            verifyFreightTravel();
            var disputed = LoomBridge.conflicts(level,servicePlan);
            if (!disputed.isEmpty()) throw new Refused(CROSSED,disputed.keySet().iterator().next());
            datum = new ModuleDatum(worker);
            verifyRetained(datum);
            if(existingCore!=null)checkFormation(existingCore,false);
            for (var m : members.values()) {
                var site = m.site;
                if(retained.containsKey(site.pos()))continue;
                if (!datum.permitted(site.pos()) || level.getBlockState(site.pos()) != site.state()
                        || site.ports() != null && !site.ports().stage(level, site.pos(), site.state()))
                    throw new Refused(CHANGED, site.pos());
            }
            for (var m : members.values()) {
                if (!retained.containsKey(m.site.pos())&&!m.part.rule().install(m.site)) throw new Refused(REFUSED, m.site.pos());
            }
            for (var m : members.values()) {
                if (!level.getBlockState(m.site.pos()).is(m.site.state().getBlock()))
                    throw new Refused(CHANGED, m.site.pos());
            }
            verifyPressTravel();
            verifyWetTravel();
            verifyRollClearance();
            if (!authorised() || !stock.pay(worker)) throw new Refused(CHANGED, pin);
            paid = true;
        } finally {
            if (!paid) rollback(before);
        }
        // No machine's onPlace, live network or neighbour callback runs
        // against an incomplete / unpaid line.
        for (var prior : before) {
            var p = prior.getPos();
            level.getBlockState(p).onPlace(level, p, prior.getState(), false);
        }
        for (var m : members.values()) if(!retained.containsKey(m.site.pos()))m.part.rule().ready(m.site);
        for (var prior : before) {
            var p = prior.getPos();
            level.markAndNotifyBlock(p, level.getChunkAt(p), prior.getState(), level.getBlockState(p),
                    Block.UPDATE_ALL, Block.UPDATE_LIMIT);
        }
    }

    private void rollback(List<BlockSnapshot> snapshots) {
        level.restoringBlockSnapshots = true;
        try {
            for (var prior : snapshots.reversed()) {
                MachinePorts.removed(level, prior.getPos());
                ModuleStage.restore(level, prior);
            }
        } finally {
            level.restoringBlockSnapshots = false;
        }
    }
}
