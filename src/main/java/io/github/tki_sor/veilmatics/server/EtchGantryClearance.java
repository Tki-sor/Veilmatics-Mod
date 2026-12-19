package io.github.tki_sor.veilmatics.server;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// Same clamp seats and swept piece for authoritative motion, installed shape,
/// and the existing blueprint/JEI demonstration. No route owns its envelope.
public final class EtchGantryClearance {
    public static final String CLAMP = "clamp";
    // Axis-aligned envelope of the carried wafer and its open fork, in blocks.
    // The clamp tie is .282 wide; this includes the side clearance at both insulators.
    public static final double JAW_HALF=.15, BELOW=.17, ABOVE=.10;
    static boolean liftFits(BlockPos bath) {
        double lift=EtchGantryPlan.railCenter(bath.above()).y()-bath.getY();
        double treatment=EtchGantryPlan.dipPoint(bath).y()-bath.getY();
        double innerMouth=1-2*(2.4/16.0);
        // The innermost blade edges in the two-contact electrode are 3.84 and 12.16
        // model pixels; the unobstructed centered lane is narrower than the enamel rim.
        double betweenContacts=(12.16-3.84)/16.0;
        return 2*JAW_HALF<Math.min(innerMouth,betweenContacts) && lift-BELOW>EtchBathLayout.LIP
                && treatment-BELOW>=EtchBathLayout.FLOOR && treatment<EtchBathLayout.LIP;
    }
    private EtchGantryClearance() {}

    public static Vec3 pickup(BlockPos p) { return seat(p,.57); }
    public static Vec3 release(BlockPos p) { return seat(p,.67); }

    private static Vec3 seat(BlockPos p,double y) { return new Vec3(p.getX()+.5,p.getY()+y,p.getZ()+.5); }

    public static PlantEnvelope.Span sweep(String id,Vec3 from,Vec3 to) {
        var box=new AABB(Math.min(from.x,to.x)-JAW_HALF,Math.min(from.y,to.y)-BELOW,Math.min(from.z,to.z)-JAW_HALF,
                         Math.max(from.x,to.x)+JAW_HALF,Math.max(from.y,to.y)+ABOVE,Math.max(from.z,to.z)+JAW_HALF);
        // Do not ignore bath side walls: a truly open route must physically
        // pass above the foundation or through the exposed window.
        return new PlantEnvelope.Span(id,PlantEnvelope.Kind.MOTION,box);
    }

    public static PlantEnvelope.Plan step(VoxelPlant.Snapshot shape,Vec3 from,Vec3 to) {
        return PlantEnvelope.plan(shape,List.of(sweep(CLAMP,from,to)),List.of());
    }

    /// A single immutable model for diagnostics; combine duplicate segments
    /// shared by several bays rather than cost proportional to each route.
    public static List<PlantEnvelope.Span> spans(EtchGantryPlan layout) {
        var out=new LinkedHashMap<AABB,PlantEnvelope.Span>();
        layout.routes().values().stream().sorted(Comparator.comparingLong(r->r.bath().asLong())).forEach(r->{
            move(out,EtchGantryPlan.railCenter(r.intake().above()),pickup(r.intake()));
            walk(out,r.inward());
            move(out,EtchGantryPlan.railCenter(r.bath().above()),EtchGantryPlan.dipPoint(r.bath()));
            walk(out,r.outward());
            move(out,EtchGantryPlan.railCenter(r.output().above()),release(r.output()));
        });
        return List.copyOf(out.values());
    }

    /// Preview and the loaded hall use the same accepted inlets, committed
    /// physical transfer cells and reachable outlet rules.
    public static EtchGantryPlan routes(VoxelPlant.Snapshot shape) { return EtchingGallery.formationGuide(shape); }
    public static PlantEnvelope.Plan plan(VoxelPlant.Snapshot shape) { return PlantEnvelope.plan(shape,spans(routes(shape))); }

    private static void walk(LinkedHashMap<AABB,PlantEnvelope.Span> out,List<BlockPos> track) {
        for(int i=1;i<track.size();i++)
            move(out,EtchGantryPlan.railCenter(track.get(i-1)),EtchGantryPlan.railCenter(track.get(i)));
    }

    private static void move(LinkedHashMap<AABB,PlantEnvelope.Span> out,Vec3 from,Vec3 to) {
        var span=sweep(CLAMP,from,to);
        out.putIfAbsent(span.box(),span);
    }
}
