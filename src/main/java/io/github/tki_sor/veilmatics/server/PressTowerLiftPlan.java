package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.PressLiftFitting.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Compile optional internal transport from literal connected rail, head and
/// facing roller cells. A dock on the other side of an air gap is not a route.
public record PressTowerLiftPlan(List<Flight> flights,PlantEnvelope.Plan clearance) {
    public static final int RAIL_LIMIT=25, DOCK_LIMIT=12;
    public record Landing(BlockPos halt,List<BlockPos> rollers,Direction socket,boolean inbound){
        public Landing{rollers=List.copyOf(rollers);}
        public BlockPos throat(){return rollers.getFirst();}
        public BlockPos transfer(){return rollers.getLast();}
        public BlockPos neighbor(){return transfer().relative(socket);}
        /// One contact pair belongs to collision, skin and rendering alike.
        public Direction incoming(int i){
            return face(rollers.get(i),i==0?halt:rollers.get(i-1));
        }
        public Direction outgoing(int i){
            return i+1==rollers.size()?socket:face(rollers.get(i),rollers.get(i+1));
        }
        private static Direction face(BlockPos from,BlockPos to){
            for(var side:Direction.Plane.HORIZONTAL)if(from.relative(side).equals(to))return side;
            throw new IllegalArgumentException("A press landing must follow its physical adjacent dock chain");
        }
    }
    public record Flight(BlockPos head,List<BlockPos> rails,Direction front,List<Landing> landings,
                         List<Direction> drives,List<Direction> electrical,int crossLeft,int crossRight){
        public Flight{rails=List.copyOf(rails);landings=List.copyOf(landings);drives=List.copyOf(drives);electrical=List.copyOf(electrical);}
        public BlockPos base(){return rails.getFirst();}
        public int top(){return rails.getLast().getY();}
        public boolean holds(BlockPos at){return base().getX()==at.getX()&&base().getZ()==at.getZ()&&
                at.getY()>=base().getY()&&at.getY()<=top();}
        public @Nullable Landing landing(int layer,boolean inbound){
            for(var stop:landings)if(stop.halt().getY()==layer&&stop.inbound()==inbound)return stop;
            return null;
        }
    }
    public PressTowerLiftPlan{flights=List.copyOf(flights);}
    public static PressTowerLiftPlan read(VoxelPlant.Snapshot shape){
        var body=shape.parts();var plans=new ArrayList<Flight>();var spaces=new ArrayList<PlantEnvelope.Span>();
        if(PressHallPlan.FAMILY.equals(shape.family()))for(var h:body.values()){
            if(!HEAD.equals(h.role()))continue;
            var top=h.pos();var front=h.state().getValue(FACING);
            var rails=new ArrayList<BlockPos>();var landings=new ArrayList<Landing>();
            for(var at=top.below();rails.size()<RAIL_LIMIT;at=at.below()){
                var rail=body.get(at);
                if(rail==null||!RAIL.equals(rail.role())||rail.state().getValue(FACING)!=front||!joint(body,at,Direction.UP))break;
                rails.addFirst(at);var stop=path(body,at,front);
                if(stop!=null)landings.add(stop);
            }
            if(rails.size()<2)continue;
            var east=front.getClockWise();var west=east.getOpposite();
            int left=crown(body,top,west),right=crown(body,top,east);
            // A drive hangs on a real seated structural beam. Connectivity
            // through a decorative frame somewhere below is not a support.
            if(left+right==0&&!role(body,top.above(),PressHallPlan.BEAM))continue;
            var drives=new ArrayList<Direction>();
            if(h.exposed(east))drives.add(east);
            if(h.exposed(west))drives.add(west);
            landings.sort(Comparator.comparingInt(s->s.halt().getY()));
            var wires=new ArrayList<Direction>();
            for(var side:Direction.values())if(h.exposed(side))wires.add(side);
            var flight=new Flight(top,rails,front,landings,drives,wires,left,right);
            plans.add(flight);
        }
        plans.sort(Comparator.comparingLong(f->f.head().asLong()));
        var accepted=exclusiveDocks(plans);
        for(var flight:accepted){
            var front=flight.front();
            for(var r:flight.rails()){
                spaces.add(guideSpan(r,front,.142,.041,.858,.72));
                spaces.add(guideSpan(r,front,.062,.693,.226,.963));
                spaces.add(guideSpan(r,front,.774,.693,.938,.963));
            }
            for(var stop:flight.landings())for(int i=0;i<stop.rollers().size();i++){
                var pos=stop.rollers().get(i);
                var guide=Set.of(pos);var id=dockId(pos);
                for(var arm:PressDockPath.at(pos,stop.incoming(i),stop.outgoing(i)))
                    spaces.add(new PlantEnvelope.Span(id,PlantEnvelope.Kind.MOTION,arm,guide));
                // Protect the active short crossing without widening the arms
                // or reviving a landing excluded by exclusiveDocks.
                var previous=i==0?stop.halt():stop.rollers().get(i-1);
                spaces.add(seam(previous,pos));
            }
        }
        return new PressTowerLiftPlan(accepted,PlantEnvelope.plan(shape,spaces));
    }

    /// A roller bed cannot contain two moving pieces merely because two
    /// shafts reach it from different sides. Leave both contested stops raw;
    /// each other stop and every real guide still belongs to its own shaft.
    /// Do not deduplicate stock boxes: distinct exposed faces into the same
    /// lawful receiver are separately arbitrated by the real item capability.
    static List<Flight> exclusiveDocks(List<Flight> candidate){
        var seen=new HashSet<BlockPos>();var contested=new HashSet<BlockPos>();
        for(var f:candidate)for(var station:f.landings())
            for(var at:station.rollers())if(!seen.add(at))contested.add(at);
        if(contested.isEmpty())return List.copyOf(candidate);
        var accepted=new ArrayList<Flight>();
        for(var f:candidate){
            var stops=f.landings().stream().filter(s->
                    s.rollers().stream().noneMatch(contested::contains)).toList();
            accepted.add(stops.size()==f.landings().size()?f:
                    new Flight(f.head(),f.rails(),f.front(),stops,f.drives(),f.electrical(),f.crossLeft(),f.crossRight()));
        }
        return List.copyOf(accepted);
    }
    private static int crown(Map<BlockPos,VoxelPlant.Part> b,BlockPos p,Direction along){
        int n=0;
        for(;n<4;n++){
            if(!role(b,p.relative(along),PressHallPlan.BEAM)||!joint(b,p,along))return n;
            p=p.relative(along);
        }
        return n;
    }
    private static @Nullable Landing path(Map<BlockPos,VoxelPlant.Part> b,BlockPos rail,Direction side){
        if(!joint(b,rail,side))return null;
        var next=rail.relative(side);var start=b.get(next);
        if(start==null||!DOCK.equals(start.role()))return null;
        boolean inbound=start.state().getValue(INBOUND);
        var walked=new LinkedHashSet<BlockPos>();
        while(walked.size()<DOCK_LIMIT&&walked.add(next)){
            var dock=b.get(next);
            if(dock==null||!DOCK.equals(dock.role())||dock.state().getValue(INBOUND)!=inbound)return null;
            var face=dock.state().getValue(FACING);
            if(dock.exposed(face))return new Landing(rail,List.copyOf(walked),face,inbound);
            if(!joint(b,next,face))return null;
            next=next.relative(face);
        }
        return null;
    }
    private static PlantEnvelope.Span guideSpan(BlockPos p,Direction front,double x0,double z0,double x1,double z1){
        AABB world=switch(front){
            case EAST -> new AABB(1-z1,0,x0,1-z0,1,x1);
            case SOUTH -> new AABB(1-x1,0,1-z1,1-x0,1,1-z0);
            case WEST -> new AABB(z0,0,1-x1,z1,1,1-x0);
            default -> new AABB(x0,0,z0,x1,1,z1);
        };
        return new PlantEnvelope.Span(guideId(p),PlantEnvelope.Kind.MOTION,world.move(p),Set.of(p));
    }
    private static PlantEnvelope.Span seam(BlockPos a,BlockPos b){
        return new PlantEnvelope.Span(seamId(a,b),PlantEnvelope.Kind.MOTION,PressDockPath.seam(a,b),Set.of(a,b));
    }
    /// Fitted flags are purely derived. Parts without an accepted guide or
    /// roller route remain visibly raw even inside a valid two-die press.
    void skin(net.minecraft.server.level.ServerLevel level,VoxelPlant.Snapshot shape){
        var accepted=new java.util.HashSet<BlockPos>();var bends=new java.util.HashMap<BlockPos,PressLiftFitting.Bend>();
        for(var f:flights){
            accepted.add(f.head());accepted.addAll(f.rails());
            for(var stop:f.landings())for(int i=0;i<stop.rollers().size();i++){
                var at=stop.rollers().get(i);
                var in=stop.incoming(i);var out=stop.outgoing(i);
                var toward=in==out.getCounterClockWise()?Bend.LEFT:
                        in==out.getClockWise()?Bend.RIGHT:Bend.STRAIGHT;
                accepted.add(at);bends.put(at,toward);
            }
        }
        for(var part:shape.parts().values())if(part.state().getBlock() instanceof PressLiftFitting){
            var live=PowerCableBlock.loaded(level,part.pos());if(live==null||!(live.getBlock() instanceof PressLiftFitting))continue;
            var cosmetic=live.setValue(FITTED,accepted.contains(part.pos()));
            if(cosmetic.hasProperty(BEND))cosmetic=cosmetic.setValue(BEND,bends.getOrDefault(part.pos(),Bend.STRAIGHT));
            if(live!=cosmetic)level.setBlock(part.pos(),cosmetic,net.minecraft.world.level.block.Block.UPDATE_CLIENTS|
                    net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
        }
    }
    public static String guideId(BlockPos p){return "lift_rail_"+p.asLong();}
    public static String dockId(BlockPos p){return "lift_dock_"+p.asLong();}
    static String seamId(BlockPos a,BlockPos b){
        return a.compareTo(b)<0?"lift_seam_"+a.asLong()+"_"+b.asLong():"lift_seam_"+b.asLong()+"_"+a.asLong();
    }
    private static boolean role(Map<BlockPos,VoxelPlant.Part> b,BlockPos p,String role){
        var t=b.get(p);return t!=null&&role.equals(t.role());}
    private static boolean joint(Map<BlockPos,VoxelPlant.Part> b,BlockPos p,Direction dir){
        var first=b.get(p);var second=b.get(p.relative(dir));
        return first!=null&&second!=null&&!first.exposed(dir)&&!second.exposed(dir.getOpposite());
    }
}
