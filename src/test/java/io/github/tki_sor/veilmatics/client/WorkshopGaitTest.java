package io.github.tki_sor.veilmatics.client;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

/// Screen bearings, immediate physics and visual turn invariants. Tested
/// independently of the current orbit or any cached player instance.
public final class WorkshopGaitTest {
    private WorkshopGaitTest() {}

    static void run() {
        if (WorkshopGait.hasDirection(Vec2.ZERO) || WorkshopGait.hasDirection(new Vec2(.0003f, .0002f)))
            throw new AssertionError("idle drift acquired a heading");
        int courses = 0;
        for (int ring = -1440; ring <= 1440; ring++) {
            float yaw = ring * .375f + .173f;
            double spin = Math.toRadians(yaw);
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
                var keys = new Vec2(x, y).normalized();
                if (!WorkshopGait.hasDirection(keys)) continue;
                float heading = WorkshopGait.bearing(yaw, keys);
                double rad = Math.toRadians(heading);
                double dx = keys.x * Math.cos(spin) - keys.y * Math.sin(spin);
                double dz = keys.y * Math.cos(spin) + keys.x * Math.sin(spin);
                if (Math.abs(dx + Math.sin(rad)) > 2e-6 || Math.abs(dz - Math.cos(rad)) > 2e-6)
                    throw new AssertionError("wrong screen course " + x + "/" + y + " at " + yaw);
                for (int start : new int[]{-181, -87, 0, 68, 180, 329}) {
                    float body = start;
                    float remaining = Math.abs(Mth.wrapDegrees(heading - body));
                    for (int i = 0; i < 6; i++) {
                        float next = WorkshopGait.step(body, heading);
                        float distance = Math.abs(Mth.wrapDegrees(heading - next));
                        if (distance > remaining + .0001f || Math.abs(next - WorkshopGait.previous(body, next)) > 54.0001f)
                            throw new AssertionError("visual turn reversed or overshot");
                        remaining = distance;
                        body = next;
                    }
                    if (remaining > .0001f) throw new AssertionError("failed to settle");
                }
                courses++;
            }
        }
        // Walking laps continuously must not accumulate a fresh 360
        // degrees each lap, even if the camera has a fractional yaw.
        for (int stride : new int[]{-180, -90, -45, 45, 90, 180}) {
            float body = .173f;
            for (int tick = 0; tick < 72_000; ++tick) {
                float target = Mth.wrapDegrees(.173f + stride * (1 + tick / 6 % 8));
                float next = WorkshopGait.step(body, target);
                float previous = WorkshopGait.previous(body, next);
                if (Math.abs(next) > 180 || Math.abs(previous - next) > 54.0001f
                        || Math.abs(Mth.wrapDegrees(previous - body)) > .0001f
                        || tick % 6 == 5 && Math.abs(Mth.wrapDegrees(target - next)) > .0001f)
                    throw new AssertionError("unbounded workshop joints at tick " + tick + " stride " + stride);
                body = next;
            }
        }
        for (int bits = 0; bits < 128; bits++) {
            var raw = new Input((bits&1)!=0,(bits&2)!=0,(bits&4)!=0,(bits&8)!=0,
                    (bits&16)!=0,(bits&32)!=0,(bits&64)!=0);
            var local = WorkshopGait.localKeys(raw);
            if (!local.forward() || local.backward() || local.left() || local.right()
                    || raw.jump()!=local.jump() || raw.sprint()!=local.sprint() || raw.shift()!=local.shift())
                throw new AssertionError("non-directional input was consumed");
        }
        System.out.println("Steering: " + courses + " screen headings, 6 start poses and 128 packet masks");
    }
}
