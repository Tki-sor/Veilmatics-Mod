package io.github.tki_sor.veilmatics.client;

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

    record Bend(Direction first, Direction last, Ring a, Ring b, Ring c, Ring d) {
        Ring section(int n) { return switch (n) {
            case 0 -> a;
            case 1 -> b;
            case 2 -> c;
            case 3 -> d;
            default -> throw new IndexOutOfBoundsException(n);
        }; }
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
