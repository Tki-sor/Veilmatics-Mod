package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// Sections are centred on the old pipe axis, in sixteenths of a block. The very same
/// two mitres define the steel rails, the glass and the liquid inside every elbow.
final class PipeProfile {
    static final int ALL = 63;
    static final float RAIL = 2.25f, CASE = 2f, WINDOW = 1.55f;
    static final Direction[] FACES = Direction.values();
    private static final double TURN = 2.5;
    private static final double MITRE = Math.sqrt(2) - 1;
    private static final Bend[] BENDS = new Bend[64];

    static {
        for (var a : FACES) for (var b : FACES) {
            if (a.ordinal() >= b.ordinal() || a.getAxis() == b.getAxis()) continue;
            var first = vector(a);
            var last = vector(b);
            var normal = first.cross(last);
            // Offset the outside edge farther than the inside edge. Both joints
            // are planes, even on risers: no overlapping cylinders or open seams.
            BENDS[bit(a) | bit(b)] = new Bend(a, b,
                    new Ring(first.scale(8), last, normal),
                    new Ring(first.scale(TURN), last.add(first.scale(MITRE)), normal),
                    new Ring(last.scale(TURN), first.add(last.scale(MITRE)), normal),
                    new Ring(last.scale(8), first, normal));
        }
    }

    private PipeProfile() {}

    record Ring(Vec3 centre, Vec3 u, Vec3 v) {
        Vec3 at(double a, double b) { return centre.add(u.scale(a)).add(v.scale(b)); }
        Ring next() { return new Ring(centre, v, u.scale(-1)); }
        Ring along(Vec3 dir, double n) { return new Ring(centre.add(dir.scale(n)), u, v); }
    }

    /// Elbows and crossing ramps share the same sweep and horizontal
    /// free-surface clip. The local ring plane is normal to the transverse axis.
    sealed interface Sweep permits Bend, Arch {
        Direction first();
        Direction last();
        Ring section(int index);
        int pieces();
        float at(int knot);
        Vec3 radial();
        Vec3 along();
    }

    record Bend(Direction first, Direction last, Ring a, Ring b, Ring c, Ring d) implements Sweep {
        @Override public int pieces() { return 3; }
        @Override public float at(int knot) { return MitredBore.knot(knot); }
        @Override public Vec3 radial() { return d.u; }
        @Override public Vec3 along() { return a.u; }
        @Override public Ring section(int n) { return switch (n) {
            case 0 -> a;
            case 1 -> b;
            case 2 -> c;
            case 3 -> d;
            default -> throw new IndexOutOfBoundsException(n);
        }; }
    }

    /// Five parts: flat collar, climbing glass, crown, descent and collar.
    /// The two plateaux are level. At the summit the lower rail of the arch
    /// clears the upper rail of the through line by half a pixel.
    static final class Arch implements Sweep {
        private final Direction axis;
        private final Vec3 vertical = vector(Direction.UP), forward;
        private final Ring[] rings = new Ring[6];
        private final float[] distances = new float[6];

        Arch(Direction axis) {
            this.axis = axis;
            forward = vector(axis);
            Vec3 normal = vertical.cross(forward);
            double[] x = {-8, -7, -2.5, 2.5, 7, 8};
            for (int i = 0; i < x.length; i++) {
                double height = i == 2 || i == 3 ? 16 * ReserveGlass.CREST : 0;
                Vec3 centre = forward.scale(x[i]).add(0, height, 0);
                rings[i] = new Ring(centre, vertical, normal);
                if (i > 0) distances[i] = distances[i-1] + (float)centre.distanceTo(rings[i-1].centre);
            }
            for (int i = 1; i < distances.length; i++) distances[i] /= distances[pieces()];
        }

        @Override public Direction first() { return axis.getOpposite(); }
        @Override public Direction last() { return axis; }
        @Override public int pieces() { return rings.length - 1; }
        @Override public float at(int knot) { return distances[knot]; }
        @Override public Ring section(int index) { return rings[index]; }
        @Override public Vec3 radial() { return vertical; }
        @Override public Vec3 along() { return forward; }
    }

    private static final Arch EAST = new Arch(Direction.EAST), SOUTH = new Arch(Direction.SOUTH);

    static Arch arch(int mask) {
        return (mask & (bit(Direction.WEST) | bit(Direction.EAST))) != 0 ? EAST : SOUTH;
    }

    static @Nullable Bend bend(int ports) { return BENDS[ports & ALL]; }
    static int bit(Direction face) { return 1 << face.ordinal(); }

    static Vec3 vector(Direction side) { return new Vec3(side.getStepX(), side.getStepY(), side.getStepZ()); }
    static Ring plane(Direction side, double distance) {
        Vec3 axis = vector(side);
        Vec3 v = vector(side.getAxis().isVertical() ? Direction.SOUTH : Direction.UP);
        return new Ring(axis.scale(distance), axis.cross(v), v);
    }

    static Direction positive(Direction face) {
        return face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? face : face.getOpposite();
    }
}
