package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ConduitBlock;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.LoomGeometry;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Ink;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// A service plan is cached in the drawing's local space: moving the cursor
/// and tiling it across a hall never rebake a single offset elbow.
final class ConduitGhost {
    private @Nullable Report source;
    private Rotation turn = Rotation.NONE;
    private final Map<BlockPos,List<LoomPart>> loom = new HashMap<>();
    private final Map<Integer,List<Pipe>> outlines = new HashMap<>();

    void clear() {
        source = null;
        loom.clear();
        outlines.clear();
    }

    void draw(Report original, Rotation rotation, Ink stamp, Ink site, BlockPos at, boolean settled) {
        if (source != original || turn != rotation) {
            clear();
            source = original;
            turn = rotation;
            for (var cell : original.cells()) if (!cell.runs().isEmpty())
                loom.put(cell.offset(original.span(),turn),cell.runs().stream().map(p -> p.rotate(turn)).toList());
        }
        if (stamp.shape().getBlock() instanceof ConduitBlock && stamp.shape().getValue(ConduitBlock.DECK)) {
            Gizmos.cuboid(new AABB(0,.8125,0,1,1,1).move(at),
                    GizmoStyle.strokeAndFill(0x98708c92,1.0f,0x186a929d)).setAlwaysOnTop();
            int tread = ConduitBlock.tread(stamp.shape().rotate(rotation));
            if (tread != 0) for (int i=1; i<=4; i++) {
                double cross = .2*i;
                var p = Vec3.atLowerCornerOf(at).add(tread == 1 ? .04 : cross,1,tread == 1 ? cross : .04);
                Gizmos.line(p,p.add(tread == 1 ? .92 : 0,0,tread == 1 ? 0 : .92),
                        0x988dd3d6,1.5f).setAlwaysOnTop();
            }
        }
        var pipes = outlines.get(stamp.key());
        if (pipes == null) {
            var local = stamp.offset(original.span(),rotation);
            var parts = loom.get(local);
            pipes = new ArrayList<>(parts.size());
            for (var p : parts) pipes.add(new Pipe(p,Conduits.form(parts,p,d -> loom.get(local.relative(d)))));
            outlines.put(stamp.key(),pipes);
        }
        boolean bad = settled && site.issue() != ModuleIssue.CLEAR && site.issue() != ModuleIssue.STOCK
                && site.issue() != ModuleIssue.RANGE;
        var origin = Vec3.atLowerCornerOf(at);
        for (var pipe : pipes) pipe.draw(site,origin,bad,settled);
    }

    private record Pipe(LoomPart part, LoomGeometry.Form form) {
        void draw(Ink site, Vec3 origin, boolean bad, boolean settled) {
            int color = bad && site.conflict() == 0 ? 0xff6541 : switch (part.kind()) {
                case WATER -> 0x52c9f6;
                case CABLE -> 0xffbc71;
                case SIGNAL -> 0x80cdb9;
                case STEAM -> 0xd1ded9;
            };
            var centre = LoomGeometry.centre(part).scale(.0625).add(origin);
            double r = part.kind().radius()/16;
            if (form.legs().isEmpty() || Integer.bitCount(part.sides()) != 2)
                Gizmos.cuboid(new AABB(centre,centre).inflate(r),
                        GizmoStyle.strokeAndFill(0xc2000000|color,1,0x35000000|color)).setAlwaysOnTop();
            for (var leg : form.legs()) {
                int bit = LoomPart.bit(leg.socket());
                var a = leg.from().scale(.0625).add(origin);
                var b = leg.to().scale(.0625).add(origin);
                boolean conflict = settled && (site.conflict() & bit) != 0;
                int rgb = conflict ? 0xff6141 : color;
                var tube = new AABB(a,b);
                Gizmos.cuboid(tube.inflate(leg.axis()==Direction.Axis.X ? 0 : r,
                                leg.axis()==Direction.Axis.Y ? 0 : r,leg.axis()==Direction.Axis.Z ? 0 : r),
                        GizmoStyle.strokeAndFill(0x88000000|rgb,1f,0x27000000|rgb)).setAlwaysOnTop();
                Gizmos.line(a,b,0xe5000000|rgb,1.75f).setAlwaysOnTop();
                if (!leg.last()) continue;
                boolean in = part.accepts(leg.socket()), out = part.sends(leg.socket());
                if (!in && !out) cap(b,leg.socket(),r,0xffec9164);
                else if (in != out) {
                    Vec3 d = b.subtract(a).normalize().scale(Math.min(a.distanceTo(b)*.36,r));
                    Vec3 tip = a.lerp(b,.5).add(d.scale(out ? 1 : -1));
                    Vec3 edge = a.lerp(b,.5);
                    Vec3 wing = cross(leg.socket(),r*.55);
                    Gizmos.line(edge.add(wing),tip,0xffecfff4,2).setAlwaysOnTop();
                    Gizmos.line(edge.subtract(wing),tip,0xffecfff4,2).setAlwaysOnTop();
                }
                if (conflict || settled && ((site.joined()|site.pending()) & bit) != 0 && (in || out))
                    cap(b,leg.socket(),r,conflict ? 0xffff6243 : (site.joined()&bit)!=0 ? 0xff76f9d7 : 0xfff6c579);
            }
        }

        private static Vec3 cross(Direction face, double r) {
            return face.getAxis() == Direction.Axis.X ? new Vec3(0,0,r) : new Vec3(r,0,0);
        }
        private static void cap(Vec3 c, Direction face, double radius, int rgb) {
            var u = cross(face,radius);
            var v = face.getAxis() == Direction.Axis.Y ? new Vec3(0,0,radius) : new Vec3(0,radius,0);
            Gizmos.rect(c.add(u).add(v),c.subtract(u).add(v),c.subtract(u).subtract(v),c.add(u).subtract(v),
                    GizmoStyle.strokeAndFill(rgb,2,0x30000000 | (rgb & 0xffffff))).setAlwaysOnTop();
        }
    }
}
