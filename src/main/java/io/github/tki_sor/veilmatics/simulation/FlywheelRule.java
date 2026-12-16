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

    /// Client-only motion. Each observed speed change begins a new analytic
    /// acceleration arc at the old angle, so FPS never affects the work or speed.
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
                previous = target = SPEED[detent];
                offset = 0;
            } else if (step != detent) {
                double dt = tick - changed;
                offset = wrap(position(dt));
                previous += (target - previous) * Math.min(1, dt / duration());
                target = SPEED[detent];
                step = detent;
                changed = tick;
            }
            return (float) wrap(position(tick - changed + Math.clamp(partialTick, 0f, 1f)));
        }

        private double position(double t) {
            double duration = duration();
            double dt = Math.min(t, duration);
            return offset + target * t + (previous - target) * dt * (1 - dt / (2 * duration));
        }

        private double duration() {
            return step == 0 ? BRAKE : RISE;
        }

        private static double wrap(double turns) {
            return turns - Math.floor(turns);
        }
    }
}
