package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.GripperMotion;
import java.util.ArrayList;

/// Test the pickup geometry without graphics. The reciprocal route must
/// still fit with the raised table tops and with ports turned around a bend.
public final class GripperMotionTest {
    private GripperMotionTest() {}

    private record Point(int x, int y, int z) {}

    private static void near(double expected, double actual) {
        if (!Double.isFinite(actual) || Math.abs(expected - actual) > .0002)
            throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static GripperMotion.Pose frame(Point a, Point b, float t, boolean laden, boolean aim) {
        var pose = GripperMotion.stroke(a.x, a.y, a.z, b.x, b.y, b.z, 0, t, laden, aim);
        double upper = Math.hypot(pose.elbowR(), pose.elbowY() - GripperMotion.PIN);
        double lower = Math.hypot(pose.reach() - pose.elbowR(),
                pose.height() + GripperMotion.WRIST - pose.elbowY());
        near(9.125, upper);
        if (!(lower > 7.24 && lower < 17 && pose.reach() >= 4.999 && pose.reach() < 21
                && pose.elbowY() > 6 && pose.elbowY() < 18 && pose.height() < 21))
            throw new AssertionError(a + " → " + b + " @ " + t + " " + pose);
        if (aim || t >= .12F) near(laden ? 1 : 0, pose.jaw());
        if (t <= .12F || t >= .88F) {
            var mark = t < .5F ? a : b;
            if (mark.x != 0 || mark.z != 0) {
                near(mark.x, pose.reach() * Math.sin(Math.toRadians(pose.yaw())));
                near(mark.z, pose.reach() * Math.cos(Math.toRadians(pose.yaw())));
                near(mark.y, pose.height());
            }
        }
        return pose;
    }

    /// Opposite trays can both use outer corners. The secondary slide
    /// starts wherever the *previous* outward swing finished, not at the
    /// pocket selected for this stroke.
    static void twinHeads() {
        near(20, AssemblyClock.armTicks(false));
        near(10, AssemblyClock.armTicks(true));
        near(400, AssemblyClock.armWatts(false));
        near(800, AssemblyClock.armWatts(true));
        for (int quarter = 0; quarter < 4; quarter++) {
            var left = new ArrayList<Point>();
            var right = new ArrayList<Point>();
            for (int sign : new int[]{-1, 1}) {
                var face = sign < 0 ? left : right;
                face.add(turn(quarter, 0, 10, sign * 7));
                face.add(turn(quarter, 0, 6, sign * 12));
                for (int x = -4; x <= 4; x += 4) for (int r = 12; r <= 20; r += 4)
                    face.add(turn(quarter, x, 14, sign * r));
            }
            for (Point a : left) for (Point b : right) for (Point prev : right) {
                for (int tick = 0; tick <= 20; tick++) {
                    float t = tick / 20F;
                    var main = frame(a, b, t, true, false);
                    var other = GripperMotion.returning(prev.x, prev.y, prev.z, a.x, a.y, a.z, b.x, b.z, t);
                    near(1, main.jaw() + other.jaw());
                    if (Math.cos(Math.toRadians(main.yaw() - other.yaw())) > -.79)
                        throw new AssertionError("Jaws crossed: " + a + " → " + b + " / " + prev + " @ " + t);
                    if (tick == 0 || tick == 20) {
                        var expected = tick == 0 ? prev : a;
                        near(expected.x, other.reach() * Math.sin(Math.toRadians(other.yaw())));
                        near(expected.z, other.reach() * Math.cos(Math.toRadians(other.yaw())));
                        near(expected.y, other.height());
                    }
                }
            }
        }
    }

    private static Point turn(int quarter, int x, int y, int z) {
        return switch (quarter) {
            case 0 -> new Point(x, y, z);
            case 1 -> new Point(-z, y, x);
            case 2 -> new Point(-x, y, -z);
            default -> new Point(z, y, -x);
        };
    }

    static void verify() {
        twinHeads();
        for (int quarter = 0; quarter < 4; quarter++) {
            var from = turn(quarter, 0, 8, -12);
            var to = turn(quarter, 0, 12, 12);
            for (int tick = 0; tick <= 20; tick++) {
                float t = tick / 20F;
                var pose = frame(from, to, t, true, false);
                float turn = GripperMotion.counterTurn(from.x, from.z, pose.yaw(), t);
                double angle = Math.toRadians(pose.yaw() + turn);
                near(to.x / 12F, Math.sin(angle));
                near(to.z / 12F, Math.cos(angle));
            }
        }
        var marks = new ArrayList<Point>();
        for (int side = -1; side <= 1; side += 2) {
            marks.add(new Point(0, side > 0 ? 16 : 0, 0));
            marks.add(new Point(12 * side, 6, 0));
            marks.add(new Point(0, 6, 12 * side));
            marks.add(new Point(7 * side, 10, 0));
            marks.add(new Point(0, 10, 7 * side));
            for (int y : new int[]{6, 12, 14}) for (int z = -4; z <= 4; z += 4)
                for (int r = 12; r <= 20; r += 4) {
                    marks.add(new Point(side * r, y, z));
                    marks.add(new Point(z, y, side * r));
                }
        }
        double min = 200, max = 0;
        for (var a : marks) for (var b : marks) {
            for (int step = 0; step <= 20; ++step) {
                float t = step / 20F;
                var pose = frame(a, b, t, true, false);
                var reverse = frame(b, a, 1 - t, false, false);
                near(pose.reach(), reverse.reach());
                near(pose.height(), reverse.height());
                near(1, Math.cos(Math.toRadians(pose.yaw() - reverse.yaw())));
                double rods = Math.hypot(pose.reach() - pose.elbowR(),
                        pose.height() + GripperMotion.WRIST - pose.elbowY());
                min = Math.min(min, rods);
                max = Math.max(max, rods);
            }
            frame(a, b, .5F, true, true);
        }
        if (max - min < 5) throw new AssertionError("The outside guides never extend");
    }
}
