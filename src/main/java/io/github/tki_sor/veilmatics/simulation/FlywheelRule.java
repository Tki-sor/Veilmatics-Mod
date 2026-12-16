package io.github.tki_sor.veilmatics.simulation;

/// A starter turns a low steady input into ONE mechanical start. There is
/// deliberately no electrical outlet: two starters cannot charge one another.
public final class FlywheelRule {
    public static final int INPUT_W = 2_000;
    public static final int INPUT_J = INPUT_W * PowerWindow.TICKS / Electrical.TICKS_PER_SECOND;
    public static final int START_J = Electrical.MOTOR_J;
    public static final int CAPACITY_J = START_J * 5 / 4;
    public static final int READY = 6;

    private FlywheelRule() {}

    public static int request(int energy) {
        return Math.min(INPUT_J, CAPACITY_J - Math.clamp(energy, 0, CAPACITY_J));
    }

    /// A separate detent for the first fractional turn, and one exclusively
    /// for a complete start. Block state is an indicator, not the account.
    public static int detent(int energy) {
        if (energy <= 0) return 0;
        if (energy >= CAPACITY_J) return READY;
        return 1 + energy * (READY - 1) / CAPACITY_J;
    }

    public static int signal(int detent) {
        return detent == READY ? 15 : 2 * detent;
    }

    /// Client-only motion. A stored detent holds the shoes apart but is not
    /// proof that the drive is turning. Each actual rise drives one metering
    /// window, then the wheel coasts down. Integrate the two arcs directly
    /// so skipping a frame (or a whole window) cannot restart the wheel.
    public static final class Spin {
        private static final double RISE = PowerWindow.TICKS * .8;
        private static final double BRAKE = 5;
        private static final double TOP = 1.16 / Electrical.TICKS_PER_SECOND;
        private static final double[] SPEED = new double[READY + 1];
        static {
            for (int i = 1; i <= READY; i++)
                SPEED[i] = TOP * Math.sqrt((i - .5) / (READY - .5));
        }

        private long changed;
        private int step = -1;
        private double offset, previous, target;

        public float angle(long tick, float partialTick, int detent) {
            if (step < 0 || tick < changed) {
                step = detent;
                changed = tick;
                previous = target = 0;
                offset = 0;
            } else if (step != detent) {
                double dt = tick - changed;
                offset = wrap(position(dt));
                previous = speed(dt);
                target = detent > step ? SPEED[detent] : 0;
                step = detent;
                changed = tick;
            }
            return (float) wrap(position(tick - changed + Math.clamp(partialTick, 0f, 1f)));
        }

        public boolean winding(long tick) {
            return target > 0 && tick >= changed && tick - changed < PowerWindow.TICKS;
        }

        private double speed(double t) {
            if (target == 0) return previous * Math.max(0, 1 - t / BRAKE);
            if (t < RISE) return previous + (target - previous) * t / RISE;
            return target * Math.clamp(1 - (t - PowerWindow.TICKS) / BRAKE, 0, 1);
        }

        private double position(double t) {
            if (target == 0) return offset + coast(t, previous);
            double powered = Math.min(t, PowerWindow.TICKS);
            double rise = Math.min(powered, RISE);
            return offset + target * powered + (previous - target) * rise * (1 - rise / (2 * RISE))
                    + coast(t - powered, target);
        }

        private static double coast(double t, double velocity) {
            double dt = Math.min(t, BRAKE);
            return velocity * dt * (1 - dt / (2 * BRAKE));
        }

        private static double wrap(double turns) {
            return turns - Math.floor(turns);
        }
    }
}
