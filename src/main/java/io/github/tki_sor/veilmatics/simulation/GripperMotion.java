package io.github.tki_sor.veilmatics.simulation;

/// Motion of a rotary shoulder. Distances are sixteenths of a block;
/// t covers one paid stroke, or one short re-aim to a new pocket. It is
/// sampled from the server's handoff time, never from the wall clock.
public final class GripperMotion {
    private GripperMotion() {}

    public static final float PIN = 8.8F;
    public static final float HATCH_RADIUS = 7.35F;
    public static float hatchHeight(float y) { return y > PIN ? 14.65F : 4.8F; }
    public static final float WRIST = 3F;

    public record Pose(float yaw, float reach, float height, float jaw, float elbowR, float elbowY) {}

    /// A nearly constant travel speed with short acceleration and braking
    /// ramps. Keep the middle of the sweep legible even at a low frame rate.
    private static float sweep(float t) {
        float u = Math.clamp((t - .17F) / .66F, 0F, 1F);
        float ramp = .22F, speed = 1F / (1F - ramp);
        if (u < ramp) return speed * .5F * u * u / ramp;
        if (u > 1F - ramp) return 1F - speed * .5F * (1F - u) * (1F - u) / ramp;
        return (u - .5F * ramp) * speed;
    }

    private static float ease(float t, float a, float b) {
        float u = Math.clamp((t - a) / (b - a), 0F, 1F);
        return u * u * (3F - 2F * u);
    }

    /// At pickup the jaws face the feeder. Counter-rotate the wrist as
    /// the arm swings away so cargo keeps its heading on an inline route.
    public static float counterTurn(float x, float z, float yaw, float t) {
        float source = (float) Math.toDegrees(Math.atan2(x, z));
        return Math.copySign(180F * (1 - sweep(t)), yaw - source);
    }

    /// Angles are measured towards +X from +Z. An empty return retraces
    /// the loaded arc, including the ambiguous straight-through case.
    public static Pose stroke(float ax, float ay, float az, float bx, float by, float bz, float facing,
                              float time, boolean held, boolean aiming) {
        return swing(ax, ay, az, bx, by, bz, facing, time, held, aiming, 0);
    }

    /// An opposed empty wrist travels through the *same* half turn as
    /// the loaded one. Two independent shortest arcs can cross on the
    /// same side of the spindle when the tray pockets are off axis.
    public static Pose returning(float ax, float ay, float az, float bx, float by, float bz,
                                 float loadedX, float loadedZ, float time) {
        float pickup = (float) Math.toDegrees(Math.atan2(bx, bz));
        float landing = (float) Math.toDegrees(Math.atan2(loadedX, loadedZ));
        float arc = landing - pickup;
        if (arc > 180) arc -= 360;
        if (arc < -180) arc += 360;
        return swing(ax, ay, az, bx, by, bz, 0, time, false, false, arc);
    }

    private static Pose swing(float ax, float ay, float az, float bx, float by, float bz, float facing,
                              float time, boolean held, boolean aiming, float parallel) {
        float r0 = (float) Math.hypot(ax, az);
        float r1 = (float) Math.hypot(bx, bz);
        float a = r0 == 0 ? facing : (float) Math.toDegrees(Math.atan2(ax, az));
        float b = r1 == 0 ? facing : (float) Math.toDegrees(Math.atan2(bx, bz));
        // The vertical delivery slot is in the rim of the turntable. A
        // through-floor feed must not drive the wrist through the axle.
        if (r0 == 0) {
            r0 = HATCH_RADIUS;
            ay = hatchHeight(ay);
        }
        if (r1 == 0) {
            r1 = HATCH_RADIUS;
            by = hatchHeight(by);
        }
        float arc = b - a;
        if (arc > 180) arc -= 360;
        if (arc < -180) arc += 360;
        if (parallel != 0) arc += 360 * Math.round((parallel - arc) / 360);
        float t = Math.clamp(time, 0F, 1F);
        float travel = sweep(t);
        float yaw = a + arc * travel;
        float radius = r0 + travel * (r1 - r0);
        float turn = Math.min(1, Math.abs(arc) / 110F);
        float inside = Math.min(radius, 7.25F);
        float retract = ease(t, .14F, .44F) - ease(t, .56F, .86F);
        radius += turn * retract * (inside - radius);
        // Translate only after the fingers have closed. Hover at the far
        // end before the next server tick can transfer the item.
        float crown = Math.max(ay, by) + (aiming ? 2.8F : 4.85F);
        crown = Math.max(crown, 12 + 3 * turn);
        float y = ay + (crown - ay) * ease(t, .12F, .37F) + (by - crown) * ease(t, .63F, .88F);
        float grip = aiming ? 1F : ease(t, 0F, .12F);
        return solve(yaw, radius, y, held ? grip : 1 - grip);
    }

    /// A fixed upper casting and a telescopic pair of guides, not two
    /// bars scaling in unison. Choose the high elbow branch of planar IK.
    public static Pose solve(float yaw, float reach, float height, float grip) {
        float dy = height + WRIST - PIN;
        float distance = (float) Math.hypot(reach, dy);
        if (distance < .001F) return new Pose(yaw, reach, height, grip, 0, PIN + 8);
        float upper = 9.125F;
        float lower = Math.max(7.25F, distance - upper + 1.7F);
        float along = (distance * distance + upper * upper - lower * lower) / (2 * distance);
        float rise = (float) Math.sqrt(Math.max(0, upper * upper - along * along));
        float elbowR = (reach * along - dy * rise) / distance;
        float elbowY = PIN + (dy * along + reach * rise) / distance;
        return new Pose(yaw, reach, height, grip, elbowR, elbowY);
    }
}
