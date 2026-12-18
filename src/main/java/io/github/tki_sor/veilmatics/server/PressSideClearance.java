package io.github.tki_sor.veilmatics.server;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Sparse clearance for a gantry press's actual internal hand-off between
/// fitted parts. It never owns inventory; the workpiece owner supplies any
/// neighbouring occupied beds or already reserved in-flight pieces.
public final class PressSideClearance {
    public static final double DECK=7/16d;
    public static final double HALF_WIDTH=.26;
    public static final double PAYLOAD_HEIGHT=6/16d;
    private static final double LIP=1d/1024d;
    private PressSideClearance(){}

    /// Each end refers to a physically installed, same-level station. The
    /// deck is the local top of the actual bed or roller, not the position
    /// of the display item. Two parts with an air gap are never one hop.
    public record Hop(BlockPos from,BlockPos to,double fromDeck,double toDeck){
        public Hop{
            from=Objects.requireNonNull(from).immutable();
            to=Objects.requireNonNull(to).immutable();
            if(from.getY()!=to.getY()||from.distManhattan(to)!=1||!local(fromDeck)||!local(toDeck))
                throw new IllegalArgumentException("Press transfer requires same-level touching seats");
        }
        public Hop(BlockPos from,BlockPos to){this(from,to,DECK,DECK);}
        public String id(){
            return "press_side_"+from.asLong()+"_"+to.asLong()+"_"+Long.toHexString(Double.doubleToLongBits(fromDeck))+
                "_"+Long.toHexString(Double.doubleToLongBits(toDeck));
        }
        public AABB pose(double progress){
            double t=Double.isFinite(progress)?Math.clamp(progress,0,1):0;
            return parcel(from.getX()+.5+t*(to.getX()-from.getX()),
                          from.getY()+fromDeck+t*(toDeck-fromDeck),
                          from.getZ()+.5+t*(to.getZ()-from.getZ()));
        }
        /// A tight axis-aligned sweep for this single straight step. Adjacent
        /// steps form an L from their pieces; they do not claim its inside.
        public AABB sweep(){return slice(0,1);}
        /// Real bounds of only the current/next movement, keeping the entire
        /// hop available for acquisition and construction clearance.
        public AABB slice(double fromProgress,double toProgress){
            return pose(fromProgress).minmax(pose(toProgress));
        }
        public PlantEnvelope.Span span(){
            // Never whitelist the whole support or a roller. Its own modelled
            // rails must really leave space for the plate above its deck.
            return new PlantEnvelope.Span(id(),PlantEnvelope.Kind.MOTION,sweep());
        }
    }

    /// Position of another real piece from its existing owner, or its next
    /// paid step reserved by that owner until the actual hand-off finishes.
    public record Load(BlockPos owner,AABB box){
        public Load{
            owner=Objects.requireNonNull(owner).immutable();Objects.requireNonNull(box);
        }
        public static Load at(BlockPos owner,Hop hop,double progress){return new Load(owner,hop.pose(progress));}
        public static Load at(BlockPos owner,BlockPos seat,double deck){
            if(!local(deck))throw new IllegalArgumentException("Invalid press deck height");
            return new Load(owner,parcel(seat.getX()+.5,seat.getY()+deck,seat.getZ()+.5));
        }
        public static Load sweeping(BlockPos owner,Hop hop){return new Load(owner,hop.sweep());}
    }

    public static final class Layout{
        private final PlantEnvelope.Plan envelope;
        private final Map<Hop,AABB> paths;
        private Layout(PlantEnvelope.Plan envelope,Map<Hop,AABB> paths){
            this.envelope=envelope;this.paths=Map.copyOf(paths);
        }
        public PlantEnvelope.Plan envelope(){return envelope;}

        /// Returns what actually prevents this specific step, with the
        /// specific cell suitable for the existing construction feedback.
        /// No scans of vacant rooms or unrelated pressure stations.
        public PlantEnvelope.@Nullable Conflict blocked(ServerLevel level,Hop hop,BlockPos owner,Iterable<Load> otherLoads){
            return occupiedSweep(level,hop,owner,otherLoads,null);
        }

        /// Once ownership has passed, only the actual trailing/moving piece
        /// intersects the next clipped envelope. Its entire previously used
        /// path is not a permanent claim on the preceding roller.
        public PlantEnvelope.@Nullable Conflict blockedSlice(ServerLevel level,Hop hop,BlockPos owner,
                                                               Iterable<Load> actualLoads,double from,double to){
            return occupiedSweep(level,hop,owner,actualLoads,hop.slice(from,to));
        }

        private PlantEnvelope.@Nullable Conflict occupiedSweep(ServerLevel level,Hop hop,BlockPos owner,
                                                                 Iterable<Load> otherLoads,@Nullable AABB window){
            var sweep=paths.get(hop);
            if(sweep==null)return stop(hop,hop.to(),PlantEnvelope.Reason.MISSING_BODY);
            var fixed=contact(level,hop,hop.from());
            if(fixed==null)fixed=contact(level,hop,hop.to());
            if(fixed==null)fixed=window==null?envelope.checkActive(level,hop.id()):envelope.checkActive(level,hop.id(),window);
            if(fixed!=null)return fixed;
            var other=occupied(window==null?sweep:window,owner,otherLoads);
            return other==null?null:stop(hop,BlockPos.containing(other.box().getCenter()),PlantEnvelope.Reason.OCCUPIED);
        }

        private PlantEnvelope.@Nullable Conflict contact(ServerLevel level,Hop hop,BlockPos at){
            var actual=PowerCableBlock.loaded(level,at);
            if(actual==null)return stop(hop,at,PlantEnvelope.Reason.OFFLINE);
            var stamp=envelope.parts().get(at);
            if(stamp==null||!(actual.getBlock() instanceof VoxelPlantBlock host)||actual.getBlock()!=stamp.state().getBlock()
                    ||host.shapeChanged(stamp.state(),actual))return stop(hop,at,PlantEnvelope.Reason.MISSING_BODY);
            return null;
        }
    }

    /// Compile once from a formed snapshot and its real plumbing. Irrelevant
    /// missing proposed contacts are not marked as permanent floor claims.
    public static Layout compile(VoxelPlant.Snapshot shape,Collection<Hop> hops){
        var paths=new LinkedHashMap<Hop,AABB>();
        for(var hop:hops)if(shape.parts().containsKey(hop.from())&&shape.parts().containsKey(hop.to()))
            paths.putIfAbsent(hop,hop.sweep());
        var spans=paths.keySet().stream().map(Hop::span).toList();
        return new Layout(PlantEnvelope.plan(shape,spans),paths);
    }

    /// Actual parcel ownership shared with existing exterior endpoint
    /// transfers, which have no two internal structural members to check.
    public static @Nullable Load occupied(AABB window,BlockPos owner,Iterable<Load> loads){
        for(var other:loads)
            if(!owner.equals(other.owner())&&window.intersects(other.box()))return other;
        return null;
    }
    public static boolean headClear(double underside,double transferDeck){
        return Double.isFinite(underside)&&local(transferDeck)&&underside>=transferDeck+PAYLOAD_HEIGHT+LIP;
    }
    private static boolean local(double deck){return Double.isFinite(deck)&&deck>=0&&deck+PAYLOAD_HEIGHT+LIP<=1;}
    private static AABB parcel(double x,double deck,double z){
        return new AABB(x-HALF_WIDTH,deck+LIP,z-HALF_WIDTH,x+HALF_WIDTH,deck+PAYLOAD_HEIGHT+LIP,z+HALF_WIDTH);
    }
    private static PlantEnvelope.Conflict stop(Hop hop,BlockPos at,PlantEnvelope.Reason why){
        return new PlantEnvelope.Conflict(hop.id(),PlantEnvelope.Kind.MOTION,at,why);
    }
}
