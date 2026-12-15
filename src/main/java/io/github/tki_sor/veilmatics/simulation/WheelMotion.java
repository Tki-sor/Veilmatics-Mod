package io.github.tki_sor.veilmatics.simulation;

/// Client-side angle of a mill wheel. A dry flume leaves the rim where it stopped.
/// Positions are integer ticks around the rim so long sessions cannot drift or lose precision.
public final class WheelMotion {
    private static final int PERIOD = ProcessWater.PUMP_TICKS;
    private static final int CHECK_TICKS = 4;
    private long last = Long.MIN_VALUE;
    private int angle, direction;

    public boolean needsContact(long tick) {
        return last == Long.MIN_VALUE || tick < last || tick - last >= CHECK_TICKS;
    }

    public void sample(long tick, int torque) {
        int next = Integer.signum(torque);
        if (last == Long.MIN_VALUE || tick < last || tick - last > PERIOD) {
            angle = Math.floorMod(Math.floorMod(tick, PERIOD) * next, PERIOD);
        } else {
            angle = Math.floorMod(angle + (tick - last) * direction, PERIOD);
        }
        last = tick;
        direction = next;
    }

    public float turns(long tick, float partial) {
        if (last == Long.MIN_VALUE) return 0;
        return (angle + (Math.floorMod(tick - last, PERIOD)
                + Math.clamp(partial, 0f, 1f)) * direction) / PERIOD;
    }

    /// Tangential component of the water at its point of contact (r × flow).
    /// Symmetric channels still count as wet in the mechanical simulation.
    public static int impulse(boolean eastAxis, int x, int y, int z,
                              double flowX, double flowY, double flowZ) {
        double torque = eastAxis ? y * flowZ - z * flowY : x * flowY - y * flowX;
        if (Math.abs(torque) > .0001) return torque > 0 ? 1 : -1;
        if (y != 0) return -y;
        return eastAxis ? z : -x;
    }
}
