package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.SolarArc.*;

/// Optical feedback, not an extra energy store. The receiver sends the same
/// eight bytes whether one or forty-eight mirrors can see it. Collection is
/// measured before the steam drum and thermal sand share the captured energy.
public final class SolarOptics {
    private static final long SITES = (1L << 48) - 1;
    public static final int STEPS = 4;

    private SolarOptics() {}

    /// 48 seats, 3 height bits, 9 heat quanta, 4 sunlight bits. At full noon
    /// the MSB is set. A full or dry drum can track but must not glow.
    public static long exposure(long seats, int height, int light, int captured) {
        seats &= SITES;
        if (height <= 0 || height > HEIGHT || seats == 0 || light <= 0) return 0;
        int sky = Math.min(light, LIGHT);
        int heat = Math.clamp(captured, 0, Long.bitCount(seats) * sky);
        return seats | (long) height << 48 | (long) heat << 51 | (long) sky << 60;
    }

    public static int sun(long word) { return (int) (word >>> 60); }
    public static int collected(long word) { return (int) (word >>> 51 & 0x1ff) * J_PER_MB; }

    public static boolean tracks(long word, int ray, int step, int height) {
        return (word >>> 48 & 7) == height && (word & bit(ray, step)) != 0;
    }

    /// Four luminous grades across the 8 kW aperture. Heat sent to an
    /// optional store can exceed that rating; the top grade stays saturated.
    public static int glow(int watts) {
        return watts <= 0 ? 0 : Math.min(watts - 1, MAX_W - 1) * STEPS / MAX_W + 1;
    }

    /// Eight banks, threaded around the tower. Outer seats do not close at
    /// once. A bank takes about eleven seconds to traverse in a normal day.
    /// This affects the mechanical pose only, never the solar energy budget.
    public static double opening(int ray, int step, double altitude) {
        int bank = (ray * 3 + step * 5) & 7;
        double x = Math.clamp((altitude - .06 - bank * .018) / .055, 0, 1);
        return x * x * (3 - 2 * x);
    }

    public record Attitude(float pitch, float roll, float opening) {}
    public static final Attitude PARKED = new Attitude(-4, 0, 0);

    /// Unit normal bisects the sun vector and the path to the crown. Resolve
    /// it through two fixed gimbals instead of spinning yaw at solar noon.
    /// In standby the banks defocus, keeping a safe gap from the receiver.
    public static Attitude aim(int ray, int step, int height, double degrees, boolean heating) {
        if (!inFocus(height, ray, step)) return PARKED;
        int x = step * east(ray), z = step * south(ray);
        double angle = Math.toRadians(degrees);
        double altitude = Math.cos(angle);
        double lift = opening(ray, step, altitude);
        if (lift <= 0) return PARKED;
        double length = Math.sqrt(x * x + z * z + height * height);
        double dx = x / length - Math.sin(angle);
        double dy = height / length + altitude;
        double dz = z / length;
        double pitch = Math.toDegrees(Math.atan2(dz, dy));
        double roll = Math.toDegrees(Math.atan2(-dx, Math.hypot(dy, dz)));
        if (!heating) roll += roll > 0 ? -9 : 9;
        return new Attitude((float) (PARKED.pitch + lift * (pitch - PARKED.pitch)),
                (float) (lift * roll), (float) lift);
    }
}
