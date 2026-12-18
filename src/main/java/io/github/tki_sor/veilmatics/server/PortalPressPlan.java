package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.PressHallPlan.BEAM;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.BED;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.COLUMN;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.ECCENTRIC;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.MAX_STROKE;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.RAM;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.Bay;
import static io.github.tki_sor.veilmatics.server.PressHallPlan.Drive;

/// Survey of a common crank axis with individual tool stations and a rear
/// load path. The fitted outline is taken only from installed beam, foot
/// and support blocks, never from the envelope between its ends.
public record PortalPressPlan(List<Bridge> bridges, Set<BlockPos> reservedDies, List<Issue> issues) {
    public static final String CROWN_LINK = "press_crown_link";
    public static final int MAX_DIES = 3;
    public static final double SHOE_INSET = 17/64d;
    public static final double LOCAL_SLIDE_HALF = .30d;
    private static final int MAX_FROM_REAR_FOOT = 2;
    public static final double SLIDE_DEPTH = 11/32d;
    public static final double SLIDE_THICKNESS = PortalPressMotion.CROSSHEAD_THICKNESS;
    public static final double UPPER_DIE_DEPTH = .72;

    public enum Fault { MISSING_BEARING, UNEVEN_FEET, OPEN_BED, NO_ALIGNED_DIE, EXCESS_DIES, SHARED_CROSSHEAD, OPEN_REAR, NO_REAR_FOOT, MISSING_GUIDE_BACK }
    public record Issue(BlockPos link, BlockPos pos, Fault reason) {
        public Component message() {
            return Component.translatable("hud.veilmatics.portal_press."+
                reason.name().toLowerCase(java.util.Locale.ROOT),pos.getX(),pos.getY(),pos.getZ());
        }
    }
    record Member(String role, @Nullable Direction facing, int exposedMask) {
        boolean exposed(Direction face) { return (exposedMask & (1 << face.get3DDataValue())) != 0; }
    }

    public record Bridge(BlockPos link, Direction front, BlockPos leftCrown, BlockPos rightCrown,
                         BlockPos leftFoot, BlockPos rightFoot, List<BlockPos> crown,
                         List<BlockPos> bedLine, List<Bay> stations, List<Drive> drives, List<BlockPos> rear) {
        public Bridge {
            crown = List.copyOf(crown);
            bedLine = List.copyOf(bedLine);
            stations = List.copyOf(stations);
            drives = List.copyOf(drives);
            rear = List.copyOf(rear);
        }
        /// Legacy fixtures can still express an isolated test beam. The
        /// actual world survey always supplies the accepted rear structure.
        public Bridge(BlockPos link, Direction front, BlockPos leftCrown, BlockPos rightCrown,
                      BlockPos leftFoot, BlockPos rightFoot, List<BlockPos> crown,
                      List<BlockPos> bedLine, List<Bay> stations, List<Drive> drives) {
            this(link,front,leftCrown,rightCrown,leftFoot,rightFoot,crown,bedLine,stations,drives,List.of());
        }
        public List<BlockPos> loadBearing(){
            var accepted=new LinkedHashSet<BlockPos>();
            accepted.addAll(crown);accepted.addAll(rear);accepted.addAll(bedLine);
            return List.copyOf(accepted);
        }
        public int span() { return stations.getFirst().span(); }
        public int bearingDistance() { return leftCrown.distManhattan(rightCrown); }
        public int bedY() { return leftFoot.getY()+1; }
        public int ramY() { return link.getY()-1; }

        /// The old shorthand now means the first actual local slider, not
        /// a synthetic slab covering unused shaft between the stations.
        public AABB slideAt(double progress) { return slideAt(stations.getFirst(),progress); }
        public AABB slideAt(Bay station,double progress){
            double y=PortalPressMotion.slideBottom(bedY(),span(),bounded(progress));
            return stationBox(station,LOCAL_SLIDE_HALF,y,y+SLIDE_THICKNESS,-SLIDE_DEPTH,SLIDE_DEPTH);
        }
        public AABB slideSweep() { return slideAt(0).minmax(slideAt(1)); }
        public AABB upperAt(Bay station, PressDieWork tool, double progress) {
            double y = slideAt(station,progress).minY;
            double reach = tool==PressDieWork.CROWN?7/16d:1/4d;
            // The wide forming shoe is wide along the common axis, not
            // front-to-back through the new rear-mounted guide rails.
            return stationBox(station,reach,y-UPPER_DIE_DEPTH,y,-.25,.25);
        }

        /// Only local sliders and actual installed tooling claim a moving
        /// envelope. The empty shaft interval and the open aisle stay free.
        public PlantEnvelope.Plan clearance(VoxelPlant.Snapshot body) {
            return clearance(body,Map.of());
        }
        public PlantEnvelope.Plan clearance(VoxelPlant.Snapshot body, Map<BlockPos,PressDieWork> tools) {
            return PlantEnvelope.plan(body,motionFullSweeps(tools));
        }

        /// The caller has already converted actual cycle phase to downward
        /// displacement. Between two paid positions, neither curve nor world
        /// structure is recomputed; only the moving geometry changes.
        public List<PlantEnvelope.Span> stepSweeps(double from, double to, Map<BlockPos,PressDieWork> tools) {
            var moves = new ArrayList<PlantEnvelope.Span>(2*stations.size());
            for (var bay : stations) {
                moves.add(new PlantEnvelope.Span(slideId(bay.die()),PlantEnvelope.Kind.MOTION,
                        slideAt(bay,from).minmax(slideAt(bay,to))));
                var tool = tools.getOrDefault(bay.die(),PressDieWork.FLAT);
                moves.add(new PlantEnvelope.Span(upperId(bay.die()),PlantEnvelope.Kind.MOTION,
                        upperAt(bay,tool,from).minmax(upperAt(bay,tool,to)),Set.of(bay.die())));
            }
            return List.copyOf(moves);
        }

        private static final double CRANK_HALF=.165,CRANK_EDGE=.075,ROD_HALF_X=.088,ROD_EDGE=.064;
        private static final int SECTORS=16;

        /// Construction looks at all possible positions in the real journal
        /// window, not a box the size of a whole crown cell.
        List<PlantEnvelope.Span> motionFullSweeps(Map<BlockPos,PressDieWork> tools){
            var pieces=new ArrayList<>(stepSweeps(0,1,tools));
            for(var bay:stations){
                double radius=PortalPressMotion.radius(span())+CRANK_EDGE;
                double center=PortalPressMotion.axisY(bay.ram().getY()+1);
                for(int i=0;i<SECTORS;i++){
                    double y0=(2d*i/SECTORS-1)*radius,y1=(2d*(i+1)/SECTORS-1)*radius;
                    double near=y0<=0&&y1>=0?0:Math.min(Math.abs(y0),Math.abs(y1));
                    double width=Math.sqrt(Math.max(0,radius*radius-near*near));
                    pieces.add(new PlantEnvelope.Span(crankId(bay.die()),PlantEnvelope.Kind.MOTION,
                        stationBox(bay,CRANK_HALF,center+y0,center+y1,-width,width)));
                }
                for(int sector=0;sector<SECTORS;sector++)
                    rods(pieces,bay,sector/(double)SECTORS,(sector+1d)/SECTORS);
            }
            return List.copyOf(pieces);
        }

        /// The server now receives absolute turn phase. The same plunger
        /// height on the way up and down is not the same rod position.
        public List<PlantEnvelope.Span> motionStepSweeps(double from,double to,Map<BlockPos,PressDieWork> tools){
            var pieces=new ArrayList<>(stepSweeps(PortalPressMotion.displacement(span(),from),
                PortalPressMotion.displacement(span(),to),tools));
            for(var bay:stations){
                double radius=PortalPressMotion.radius(span())+CRANK_EDGE;
                double center=PortalPressMotion.axisY(bay.ram().getY()+1);
                // The occupied circle was already resolved as real strips
                // during formation. This window selects precisely them.
                pieces.add(new PlantEnvelope.Span(crankId(bay.die()),PlantEnvelope.Kind.MOTION,
                    stationBox(bay,CRANK_HALF,center-radius,center+radius,-radius,radius)));
                rods(pieces,bay,from,to);
            }
            return List.copyOf(pieces);
        }

        private void rods(List<PlantEnvelope.Span> pieces,Bay bay,double from,double to){
            double length=PortalPressMotion.rodLength(span());
            int segments=Math.max(1,(int)Math.ceil(length/.72));
            // Endpoints plus the true extrema on each rotating half.
            double low=Math.min(from,to),high=Math.max(from,to);
            var sample=new ArrayList<RodPose>();
            sample.add(rodPose(bay,low));
            if(low!=high){
                for(double vertex=.25;vertex<1;vertex+=.25)
                    if(vertex>low&&vertex<high)sample.add(rodPose(bay,vertex));
                sample.add(rodPose(bay,high));
            }
            for(int i=0;i<segments;i++){
                double lower=i/(double)segments,upper=(i+1d)/segments;
                double yMin=Double.POSITIVE_INFINITY,yMax=Double.NEGATIVE_INFINITY;
                double zMin=Double.POSITIVE_INFINITY,zMax=Double.NEGATIVE_INFINITY;
                for(var joint:sample){
                    yMin=Math.min(yMin,joint.lowerY()+(joint.upperY()-joint.lowerY())*lower);
                    yMax=Math.max(yMax,joint.lowerY()+(joint.upperY()-joint.lowerY())*upper);
                    zMin=Math.min(zMin,Math.min(joint.upperZ()*lower,joint.upperZ()*upper));
                    zMax=Math.max(zMax,Math.max(joint.upperZ()*lower,joint.upperZ()*upper));
                }
                double width=i==0?.129:ROD_HALF_X;
                double edge=i==0||i+1==segments?.073:ROD_EDGE;
                pieces.add(new PlantEnvelope.Span(rodId(bay.die(),i),PlantEnvelope.Kind.MOTION,
                    stationBox(bay,width,yMin-edge,yMax+edge,zMin-edge,zMax+edge)));
            }
        }

        private record RodPose(double lowerY,double upperY,double upperZ) {}
        private RodPose rodPose(Bay bay,double turn){
            double lower=PortalPressMotion.slideBottom(bedY(),span(),PortalPressMotion.displacement(span(),turn))
                +PortalPressMotion.SHOE_PIN;
            return new RodPose(lower,PortalPressMotion.pinY(bay.ram().getY()+1,span(),turn),
                PortalPressMotion.pinZ(span(),turn));
        }

        private AABB stationBox(Bay bay,double halfX,double bottom,double top,double zMin,double zMax){
            double x=bay.die().getX()+.5,z=bay.die().getZ()+.5;
            var depth=front.getOpposite();
            double a=zMin*depth.getAxisDirection().getStep(),b=zMax*depth.getAxisDirection().getStep();
            return depth.getAxis()==Direction.Axis.Z
                ?new AABB(x-halfX,bottom,z+Math.min(a,b),x+halfX,top,z+Math.max(a,b))
                :new AABB(x+Math.min(a,b),bottom,z-halfX,x+Math.max(a,b),top,z+halfX);
        }

        private static double bounded(double v) {
            return Double.isFinite(v)?Math.clamp(v,0,1):0;
        }
    }

    public PortalPressPlan {
        bridges = List.copyOf(bridges);
        reservedDies = Set.copyOf(reservedDies);
        issues = List.copyOf(issues);
    }

    public static PortalPressPlan read(VoxelPlant.Snapshot body) {
        if (!PressHallPlan.FAMILY.equals(body.family())) return new PortalPressPlan(List.of(),Set.of(),List.of());
        var cells = new HashMap<BlockPos,Member>();
        for (var p : body.parts().values()) {
            var facing = (CROWN_LINK.equals(p.role())||ECCENTRIC.equals(p.role()))
                    &&p.state().hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    ?p.state().getValue(BlockStateProperties.HORIZONTAL_FACING):null;
            cells.put(p.pos(),new Member(p.role(),facing,p.exposedMask()));
        }
        return readMembers(cells);
    }

    /// An absent chunk or conflicted controller is not evidence of missing steel.
    static boolean canDiagnose(VoxelPlant.Snapshot body) {
        return body.phase()==VoxelPlant.Phase.FORMED||body.phase()==VoxelPlant.Phase.INCOMPLETE;
    }

    @Nullable Issue issueFor(BlockPos link) {
        for(var issue:issues)if(issue.link().equals(link))return issue;
        return null;
    }

    /// Translate a real proposal to the same per-part collision skin the
    /// machine will install. Never synthesize a removed retained member:
    /// consult the currently loaded state on every non-proposed cell.
    public Function<BlockPos,@Nullable BlockState> collisionProjection(VoxelPlant.Snapshot body,
            Function<BlockPos,@Nullable BlockState> proposed,
            Function<BlockPos,@Nullable BlockState> loaded) {
        if(!body.formed()||bridges.isEmpty())return proposed;
        var sections=PortalPressSkin.sections(this);
        var dies=PortalPressSkin.dieAxes(this);
        var styledDies=PortalPressSkin.artDies(this);
        var mount=PortalPressSkin.cabinetMount(this,body.core());
        var crowns=new HashSet<BlockPos>();
        var styledHeads=new HashSet<BlockPos>();
        var cranks=new HashSet<BlockPos>();
        for(var bridge:bridges){
            crowns.add(bridge.link());
            if(PortalPressArtSample.isArtLine(bridge))styledHeads.add(bridge.link());
            for(var die:bridge.stations())cranks.add(die.ram().above());
        }
        return at->{
            var contour=sections.get(at);
            boolean crown=crowns.contains(at);
            var requested=proposed.apply(at);
            var die=dies.get(at);
            boolean cabinet=at.equals(body.core())&&mount!=PressHallController.ArtMount.NONE;
            if(contour==null&&!crown&&die==null&&!cabinet)return requested;
            var candidate=requested==null?loaded.apply(at):requested;
            var expected=body.parts().get(at);
            if(candidate==null||expected==null||!candidate.is(expected.state().getBlock())
                    ||!(candidate.getBlock() instanceof VoxelPlantBlock live)
                    ||live.shapeChanged(expected.state(),candidate))return requested;
            if(cabinet&&live instanceof PressHallController)
                return PressHallController.artMount(VoxelPlant.projected(body,expected,candidate),mount);
            if(die!=null&&live instanceof PressHallBed){
                var front=styledDies.get(at);
                // A fresh drawing does not contain a stored forming die.
                // A still-present fitted one keeps the source's true section.
                var here=requested==null?candidate:loaded.apply(at);
                boolean forming=here!=null&&here.is(candidate.getBlock())&&!live.shapeChanged(candidate,here)
                    &&PressHallBed.hasFormingSaddle(here);
                if(front!=null)return PressHallBed.fittedArt(VoxelPlant.projected(body,expected,candidate),front,forming);
                return PressHallBed.fitted(VoxelPlant.projected(body,expected,candidate),die,forming);
            }
            if(contour!=null&&live instanceof PressHallPart)
                return VoxelPlant.projected(body,expected,candidate).setValue(PortalPressSkin.PORTAL,contour);
            if(crown&&live instanceof PortalPressLink)
                return PortalPressLink.fitted(VoxelPlant.projected(body,expected,candidate),true,
                    cranks.contains(at),styledHeads.contains(at));
            return requested;
        };
    }

    /// Survey adapter: structural math needs positions, assigned roles and
    /// actual two-way joints, never a pretend world with loaded chunks.
    static PortalPressPlan readMembers(Map<BlockPos,Member> cells) {
        var bridges = new ArrayList<Bridge>();
        var reserved = new HashSet<BlockPos>();
        var issues = new ArrayList<Issue>();
        for (var marker : cells.entrySet().stream().filter(p->CROWN_LINK.equals(p.getValue().role()))
                .sorted(Comparator.comparingLong(p->p.getKey().asLong())).toList()) {
            var front = marker.getValue().facing();
            if (front==null || !front.getAxis().isHorizontal()) continue;
            var link = marker.getKey();
            var along = front.getClockWise();
            var left = shaft(cells,link,along.getOpposite());
            var crown = new ArrayList<BlockPos>(left.reversed());
            crown.add(link);
            crown.addAll(shaft(cells,link,along));

            var mounted = new LinkedHashSet<BlockPos>();
            for(var anchor:crown){
                var die=dieBeneath(cells,anchor);
                if(die!=null)mounted.add(die);
            }
            // An incomplete C-frame cannot quietly run its mounted dies as
            // an old independent machine.
            reserved.addAll(mounted);
            if(mounted.isEmpty()){
                issues.add(new Issue(link,link.below(3),Fault.NO_ALIGNED_DIE));
                continue;
            }
            List<BlockPos> floor=List.of();
            int y=mounted.getFirst().getY();
            for(int level:mounted.stream().map(BlockPos::getY).distinct().toList()){
                var candidate=bed(cells,crown,along,level-1);
                if(candidate.size()>floor.size()){
                    floor=candidate;y=level;
                }
                if(floor.size()==crown.size())break;
            }
            if(floor.size()!=crown.size()){
                var missing=crown.get(floor.size());
                issues.add(new Issue(link,new BlockPos(missing.getX(),y-1,missing.getZ()),Fault.OPEN_BED));
                continue;
            }
            var stations=new ArrayList<Bay>();
            var rear=new ArrayList<BlockPos>();
            var supported=new ArrayList<BlockPos>();
            var back=front.getOpposite();
            for(var cap:crown){
                var rib=cap.relative(back);
                if(!role(cells,rib,BEAM)||!joint(cells,cap,back)
                        ||(!rear.isEmpty()&&!joint(cells,rib.relative(along.getOpposite()),along))){
                    issues.add(new Issue(link,rib,Fault.OPEN_REAR));break;
                }
                rear.add(rib);
            }
            if(rear.size()!=crown.size())continue;
            var loadGaps=new HashMap<BlockPos,BlockPos>();
            for(var rib:List.copyOf(rear)){
                var post=rib;
                while(post.getY()>y&&role(cells,post.below(),COLUMN)&&joint(cells,post,Direction.DOWN)){
                    post=post.below();rear.add(post);
                }
                var behind=post.below();
                loadGaps.put(rib,behind);
                if(post.getY()!=y)continue;
                if(role(cells,behind,BEAM)&&joint(cells,post,Direction.DOWN)&&joint(cells,behind,front)){
                    rear.add(behind);supported.add(rib);
                }
            }
            var unsupported=crown.stream().filter(cap->supported.stream().noneMatch(rib->
                    rib.distManhattan(cap.relative(back))<=MAX_FROM_REAR_FOOT)).findFirst().orElse(null);
            if(unsupported!=null){
                var rib=unsupported.relative(back);
                var failed=loadGaps.getOrDefault(rib,rib.below());
                issues.add(new Issue(link,failed,Fault.NO_REAR_FOOT));continue;
            }
            for(var cap:crown){
                var ram=cap.below();
                if(!role(cells,ram,RAM)||!joint(cells,cap,Direction.DOWN))continue;
                var die=new BlockPos(cap.getX(),y,cap.getZ());
                if(!mounted.contains(die)||!joint(cells,die,Direction.DOWN)){
                    issues.add(new Issue(link,die,Fault.NO_ALIGNED_DIE));continue;
                }
                boolean guided=true;
                for(var guide=ram.relative(back);guide.getY()>y;guide=guide.below()){
                    if(!rear.contains(guide)||!role(cells,guide,COLUMN)){
                        issues.add(new Issue(link,guide,Fault.MISSING_GUIDE_BACK));guided=false;break;
                    }
                }
                if(guided)stations.add(new Bay(die,ram,crown.getFirst(),crown.getLast(),ram.getY()-y,null));
            }
            if(stations.isEmpty())continue;
            if (stations.size()>MAX_DIES) {
                // Do not silently ignore any real aligned tool above the
                // supported count or fall back to an invisible stroke.
                // An extra aligned tool prevents this entire crosshead from
                // forming, so it precedes any optional misaligned station.
                issues.addFirst(new Issue(link,stations.get(MAX_DIES).die(),Fault.EXCESS_DIES));
                continue;
            }
            bridges.add(new Bridge(link,front,crown.getFirst(),crown.getLast(),floor.getFirst(),floor.getLast(),
                crown,floor,stations,drives(cells,crown,along),rear));
        }
        // Different real crossheads cannot buy motion for a shared die.
        var taken = new HashSet<BlockPos>();
        var conflicted = new HashSet<BlockPos>();
        for (var bridge : bridges) for (var station : bridge.stations())
            if (!taken.add(station.die())) conflicted.add(station.die());
        if (!conflicted.isEmpty()) {
            for (var bridge : bridges) for (var station : bridge.stations())
                if(conflicted.contains(station.die()))
                    issues.addFirst(new Issue(bridge.link(),station.die(),Fault.SHARED_CROSSHEAD));
            bridges.removeIf(b->b.stations().stream().anyMatch(p->conflicted.contains(p.die())));
        }
        return new PortalPressPlan(bridges,reserved,issues);
    }

    private static List<BlockPos> shaft(Map<BlockPos,Member> cells,BlockPos link,Direction along){
        var line=new ArrayList<BlockPos>();
        var at=link;
        while(line.size()<VoxelPlant.PART_LIMIT){
            var next=at.relative(along);
            if(!role(cells,next,BEAM)||!joint(cells,at,along))break;
            line.add(next);at=next;
        }
        return line;
    }

    private static List<BlockPos> bed(Map<BlockPos,Member> cells,List<BlockPos> crown,Direction along,int y){
        var floor=new ArrayList<BlockPos>();
        for(var cap:crown){
            var foot=new BlockPos(cap.getX(),y,cap.getZ());
            if(!role(cells,foot,BEAM)||(!floor.isEmpty()&&!joint(cells,floor.getLast(),along)))break;
            floor.add(foot);
        }
        return List.copyOf(floor);
    }

    private static @Nullable BlockPos dieBeneath(Map<BlockPos,Member> cells, BlockPos crown) {
        var ram = crown.below();
        if (!role(cells,ram,RAM)||!joint(cells,crown,Direction.DOWN)) return null;
        for (int drop=1;drop<=MAX_STROKE;drop++) {
            var p = ram.below(drop);
            if (!cells.containsKey(p)) continue;
            return drop>=2 && role(cells,p,BED)?p:null;
        }
        return null;
    }

    private static List<Drive> drives(Map<BlockPos,Member> cells,List<BlockPos> crown,Direction right){
        var result=new ArrayList<Drive>(2);
        drive(cells,crown.getFirst(),right.getOpposite(),result);
        drive(cells,crown.getLast(),right,result);
        return List.copyOf(result);
    }

    private static void drive(Map<BlockPos,Member> cells,BlockPos end,Direction side,List<Drive> result){
        var at=end.relative(side);var part=cells.get(at);
        if(part!=null&&ECCENTRIC.equals(part.role())&&joint(cells,end,side)&&part.exposed(side)&&part.facing()==side)
            result.add(new Drive(at,side));
    }

    public static String slideId(BlockPos at) { return "portal_slide_"+at.asLong(); }
    public static String upperId(BlockPos at) { return "portal_upper_"+at.asLong(); }
    public static String crankId(BlockPos at) { return "portal_crank_"+at.asLong(); }
    public static String rodId(BlockPos at,int segment) { return "portal_rod_"+at.asLong()+"_"+segment; }

    private static boolean role(Map<BlockPos,Member> cells, BlockPos p, String role) {
        var part = cells.get(p);
        return part!=null && role.equals(part.role());
    }
    private static boolean joint(Map<BlockPos,Member> cells, BlockPos at, Direction d) {
        var a = cells.get(at); var b = cells.get(at.relative(d));
        return a!=null && b!=null && !a.exposed(d) && !b.exposed(d.getOpposite());
    }
}
