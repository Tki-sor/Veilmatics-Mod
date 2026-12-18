package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// Literal part-to-part contact for the horizontal portal press. A planned
/// route does not own any material. No contact is inferred through an air gap.
public record PressBedRoute(Map<BlockPos,Route> feeds,Map<BlockPos,Route> ejects,
                            Map<BlockPos,Seat> seats,Set<BlockPos> feedRequested,Set<BlockPos> ejectRequested) {
    public static final String INTAKE="press_bed_intake", PUSHER="press_bed_pusher", ROLLER="press_bed_rollout";
    public static final double STOCK_Y=7/16d;
    public enum Flow { IN, OUT }

    public record Die(BlockPos at,Direction feedFace,Direction productFace) {
        public Die {at=at.immutable();}
        static int packMouths(Direction feed,Direction product){return 6*feed.get3DDataValue()+product.get3DDataValue();}
        static @Nullable Die unpackMouths(BlockPos at,int packed){
            if(packed<0||packed>=36)return null;
            return new Die(at,Direction.from3DDataValue(packed/6),Direction.from3DDataValue(packed%6));
        }
    }
    public record MouthConflict(BlockPos at,Flow flow,Direction face) {
        public Component message(){
            var key=flow==Flow.IN?"rear_inlet":"rear_outlet";
            return Component.translatable("status.veilmatics.press_bed.probe."+key,at.getX(),at.getY(),at.getZ());
        }
    }

    /// Diagnose only the recognized rear casting of an accepted C-frame
    /// station. An empty notch, another die's support, or a loose and
    /// unfinished proposal cannot masquerade as a plugged material face.
    public static @Nullable MouthConflict mouthConflict(PortalPressPlan.Bridge bridge,Die die){
        if(bridge.stations().stream().noneMatch(seat->seat.die().equals(die.at())))return null;
        var feed=die.at().relative(die.feedFace());
        if(die.feedFace()==bridge.front().getOpposite()&&bridge.rear().contains(feed))
            return new MouthConflict(feed,Flow.IN,die.feedFace());
        var output=die.at().relative(die.productFace());
        if(die.productFace()==bridge.front().getOpposite()&&bridge.rear().contains(output))
            return new MouthConflict(output,Flow.OUT,die.productFace());
        return null;
    }

    public record Contact(BlockPos at,Direction inward,Direction outward) {
        public Contact{at=at.immutable();}
    }
    public record Route(BlockPos die,Flow flow,List<Contact> contacts){
        public Route{die=die.immutable();contacts=List.copyOf(contacts);}
        public Contact throat(){return contacts.getFirst();}
        public Contact end(){return contacts.getLast();}
        public BlockPos outside(){var end=end();return end.at().relative(end.outward());}
    }
    /// All physical backwards contacts on an output merge. Each merged bed
    /// still has ordinary, independent motion toward one literal next face.
    public record Seat(BlockPos at,String role,Flow flow,Set<Direction> joinedBack,Direction outward,boolean terminal) {
        public Seat{at=at.immutable();joinedBack=Set.copyOf(joinedBack);}
        public BlockPos outside(){return at.relative(outward);}
    }

    public PressBedRoute{
        feeds=Collections.unmodifiableMap(new LinkedHashMap<>(feeds));
        ejects=Collections.unmodifiableMap(new LinkedHashMap<>(ejects));
        seats=Collections.unmodifiableMap(new LinkedHashMap<>(seats));
        feedRequested=Set.copyOf(feedRequested);ejectRequested=Set.copyOf(ejectRequested);
    }

    public static PressBedRoute read(VoxelPlant.Snapshot assembly,List<Die> dies){
        var body=assembly.parts();var openFeeds=new LinkedHashMap<BlockPos,Route>();var openEjects=new LinkedHashMap<BlockPos,Route>();
        var feedIntent=new LinkedHashSet<BlockPos>();var ejectIntent=new LinkedHashSet<BlockPos>();
        if(assembly.formed())for(var die:dies){
            add(body,die.at(),die.feedFace(),Flow.IN,feedIntent,openFeeds);
            add(body,die.at(),die.productFace(),Flow.OUT,ejectIntent,openEjects);
        }
        // Explicit feeds are dedicated to a real die. Only output rollers
        // may merge; a shared pusher or intake body cannot face two dies.
        var feedOwner=new HashMap<BlockPos,Integer>();var pushOwner=new HashMap<BlockPos,Integer>();
        for(var r:openFeeds.values())for(var a:r.contacts())feedOwner.merge(a.at(),1,Integer::sum);
        for(var r:openEjects.values())pushOwner.merge(r.throat().at(),1,Integer::sum);
        openFeeds.values().removeIf(r->r.contacts().stream().anyMatch(c->feedOwner.get(c.at())>1));
        openEjects.values().removeIf(r->pushOwner.get(r.throat().at())>1);

        var seats=new LinkedHashMap<BlockPos,Seat>();
        for(var paths:List.of(openFeeds,openEjects))for(var r:paths.values()){
            for(int i=0;i<r.contacts().size();i++){
                var c=r.contacts().get(i);var existing=seats.get(c.at());
                var in=new HashSet<Direction>();if(existing!=null)in.addAll(existing.joinedBack());
                in.add(c.inward());
                seats.put(c.at(),new Seat(c.at(),body.get(c.at()).role(),r.flow(),in,c.outward(),i==r.contacts().size()-1));
            }
        }
        return new PressBedRoute(openFeeds,openEjects,seats,feedIntent,ejectIntent);
    }

    private static void add(Map<BlockPos,VoxelPlant.Part> body,BlockPos die,Direction face,Flow flow,
                            Set<BlockPos> intended,Map<BlockPos,Route> found){
        if(!face.getAxis().isHorizontal())return;
        var from=die.relative(face);var first=body.get(from);
        if(first==null||!isSeat(first.role()))return;
        intended.add(die);
        var endRole=flow==Flow.IN?INTAKE:PUSHER;
        if(!first.role().equals(endRole)||!joined(body,die,face))return;
        var seen=new LinkedHashSet<BlockPos>();var chain=new ArrayList<Contact>();
        Direction incoming=face.getOpposite();var at=from;
        // The actual assembly is already bounded by its surveyed members.
        // Retain cycle detection without making a legal wider bed lose its
        // outlet merely because it requires an eleventh physical contact.
        while(seen.add(at)){
            var p=body.get(at);
            if(p==null)return;
            if(!chain.isEmpty()&&(!ROLLER.equals(p.role())||p.state().getValue(PressBedTransferBlock.INBOUND)!=(flow==Flow.IN)))return;
            var outward=p.state().getValue(PressBedTransferBlock.FACING);
            if(outward==incoming)return;
            chain.add(new Contact(at,incoming,outward));
            if(p.exposed(outward)){
                // An actual elbow needs the lateral roller beyond the
                // pusher. The adjacent outside box alone is not an arm.
                if(chain.size()==1&&outward!=incoming.getOpposite())return;
                found.put(die,new Route(die,flow,chain));
                return;
            }
            if(!joined(body,at,outward))return;
            incoming=outward.getOpposite();at=at.relative(outward);
        }
    }

    public static boolean isSeat(String role){return INTAKE.equals(role)||PUSHER.equals(role)||ROLLER.equals(role);}

    private static boolean joined(Map<BlockPos,VoxelPlant.Part> body,BlockPos from,Direction d){
        var a=body.get(from);var b=body.get(from.relative(d));
        return a!=null&&b!=null&&!a.exposed(d)&&!b.exposed(d.getOpposite());
    }
}
