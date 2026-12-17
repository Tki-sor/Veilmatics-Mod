package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Pixel-space swept prisms. All users (placement, outline, collision,
/// hit testing and rendering) share this centreline and fitting envelope.
public final class LoomGeometry {
    private LoomGeometry() {}
    private static final Direction[] FACES = Direction.values();
    private static final ConcurrentHashMap<Integer, Form> CACHE = new ConcurrentHashMap<>();

    public record Leg(Vec3 from, Vec3 to, Direction socket, boolean last) {
        public Direction.Axis axis() {
            return from.x != to.x ? Direction.Axis.X : from.y != to.y ? Direction.Axis.Y : Direction.Axis.Z;
        }
        public AABB tube(double r) {
            return new AABB(from, to).inflate(r).intersect(UNIT);
        }
    }

    public record Form(List<Leg> legs, List<AABB> boxes, VoxelShape outline) {
        public boolean meets(Form peer) {
            for (var a : boxes) for (var b : peer.boxes)
                if (a.intersects(b)) return true;
            return false;
        }
    }

    private static final AABB UNIT = new AABB(0,0,0,16,16,16);

    public static double sleeve(LoomPart part) { return part.kind().radius() + .375; }
    public static Vec3 centre(LoomPart part) {
        return new Vec3(part.x(), part.y() == 3 ? 2.5 : part.y(), part.z());
    }
    public static Vec3 on(Vec3 p, Direction.Axis axis, double n) {
        return switch (axis) {
            case X -> new Vec3(n,p.y,p.z);
            case Y -> new Vec3(p.x,n,p.z);
            case Z -> new Vec3(p.x,p.y,n);
        };
    }

    public static Form form(LoomPart p) {
        int key = p.kind().ordinal() | p.x()<<2 | p.y()<<6 | p.z()<<10 | p.sides()<<14;
        return CACHE.computeIfAbsent(key, k -> build(p, null));
    }

    /// The elbow is installed on one side only. The face on the other side
    /// stays at its native height, so mismatched lanes meet without a gap.
    static Form build(LoomPart p, Vec3[] targets) {
        var legs = new ArrayList<Leg>(4);
        var boxes = new ArrayList<AABB>(8);
        var centre = centre(p);
        for (var d : FACES) {
            if ((p.sides() & LoomPart.bit(d)) == 0) continue;
            var axis = d.getAxis();
            int sign = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1;
            int end = sign > 0 ? 16 : 0;
            var start = centre;
            var target = targets == null ? null : targets[d.ordinal()];
            if (target != null) {
                var elbow = on(start, axis, end - sign * 2.5);
                var next = on(target, axis, end - sign * 2.5);
                if (!start.equals(elbow)) legs.add(new Leg(start, elbow, d, false));
                start = elbow;
                for (var turn : Direction.Axis.values()) {
                    if (turn == axis || start.get(turn) == next.get(turn)) continue;
                    var bend = on(start, turn, next.get(turn));
                    legs.add(new Leg(start, bend, d, false));
                    start = bend;
                }
            }
            legs.add(new Leg(start, on(start, axis, end), d, true));
        }
        double r = p.kind().radius(), f = sleeve(p);
        boxes.add(new AABB(centre,centre).inflate(f).intersect(UNIT));
        for (var leg : legs) {
            boxes.add(leg.tube(r));
            var joint = leg.to();
            boxes.add(new AABB(joint,joint).inflate(f).intersect(UNIT));
        }
        VoxelShape shape = Shapes.empty();
        for (var b : boxes)
            shape = Shapes.or(shape, Shapes.box(b.minX/16,b.minY/16,b.minZ/16,b.maxX/16,b.maxY/16,b.maxZ/16));
        return new Form(List.copyOf(legs), List.copyOf(boxes), shape);
    }
}
