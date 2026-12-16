package io.github.tki_sor.veilmatics.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/// The frame clock is supplied by the caller. Exercise slow frames, a
/// missed render, a fast double tap, and a moving target near ±180°.
final class CameraRailTest {
    private CameraRailTest() {}

    private static void departure() {
        Vec3 sheet = new Vec3(18.11, -53, 7.35);
        for (int degree = 100; degree <= 320; degree++) {
            var ray = Vec3.directionFromRotation(degree * .25F, 260.75F);
            for (float length : new float[]{6, 10.25F, 15, 32, 72}) {
                var eye = sheet.subtract(ray.scale(length));
                float boom = CameraRail.leavingPlane(length, ray.y);
                var aim = eye.add(ray.scale(boom));
                if (aim.y - .1 <= sheet.y || boom >= length || length - boom > .30)
                    throw new AssertionError("near-plane corners in floor: " + aim);
                if (aim.subtract(ray.scale(boom)).distanceToSqr(eye) > 1E-16)
                    throw new AssertionError("panned exit moved the eye");
            }
        }
        if (CameraRail.leavingPlane(.05F, -.6) != 0 || CameraRail.leavingPlane(6F, 0) != 6F)
            throw new AssertionError("reverse through eye level");
    }

    static void check() {
        departure();
        var rail = new CameraRail();
        Vec3 a = new Vec3(11, 65, 31);
        Vec3 b = new Vec3(3, 63, -17);
        for (int yaw = -720; yaw < 720; yaw += 7) {
            for (int bearing = -180; bearing < 180; bearing += 17) {
                var start = new CameraRail.Shot(a, 17, yaw, 58F, 40F);
                rail.from(start, 10, CameraRail.MODE);
                rail.sample(10 + CameraRail.MODE / 2, false);
                var mid = rail.align(b, 0F, bearing, -15, rail.fov(74));
                float turn = Mth.wrapDegrees(bearing - yaw);
                if (mid.radius() != 8.5F || mid.yaw() != yaw + turn / 2
                        || !mid.target().equals(a.lerp(b, .5)) || mid.fov() != 57 || mid.pitch() != 21.5F)
                    throw new AssertionError("mid-arc " + mid);
                rail.from(mid, 23, CameraRail.MODE);
                rail.sample(23, false);
                var reverse = rail.align(a, 17, yaw, 58F, rail.fov(40));
                if (!reverse.equals(mid)) throw new AssertionError("reverse snapped");
                rail.sample(23 + CameraRail.MODE, false);
                if (rail.moving() || !rail.align(a, 17, yaw, 58F, rail.fov(40)).equals(start))
                    throw new AssertionError("stale camera");
            }
        }

        rail.from(new CameraRail.Shot(a, 18, 0, 55, 40), 10, CameraRail.MODE);
        rail.sample(10 + CameraRail.MODE / 2, false);
        var towards = rail.align(b, 0, 179, 15, 55);
        var over = rail.align(b, 0, -179, 15, 55);
        if (over.yaw() - towards.yaw() != 1) throw new AssertionError("antipode jump");
        rail.drag(15, 5);
        var drag = rail.align(b, 0, -164, 20, 55);
        if (drag.yaw() != over.yaw() + 15 || drag.pitch() != over.pitch() + 5)
            throw new AssertionError("orbit lag");
        rail.sample(11, true);
        if (rail.moving() || rail.fov(40) != 40) throw new AssertionError("reduced motion");

        if (rail.constrain(20, 3, 0, false) != 3 || rail.constrain(20, 20, 0, false) != 3)
            throw new AssertionError("wall contact");
        float opening = rail.constrain(20, 20, 65_000_000L, false);
        if (opening <= 3 || opening >= 20) throw new AssertionError("wall release");
        if (rail.constrain(20, 1, 80_000_000L, false) != 1
                || rail.constrain(20, 20, 260_000_000L, false) != 20)
            throw new AssertionError("second wall");
        if (rail.constrain(20, 2, 270_000_000L, true) != 2
                || rail.constrain(20, 20, 271_000_000L, true) != 20)
            throw new AssertionError("reduced collision");
        if (CameraRail.zoom(7, 30, 0) != 7 || CameraRail.zoom(7, 30, CameraRail.WHEEL) != 30)
            throw new AssertionError("wheel timing");
    }
}
