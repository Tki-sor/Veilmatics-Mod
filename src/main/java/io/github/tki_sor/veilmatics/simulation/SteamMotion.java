package io.github.tki_sor.veilmatics.simulation;

/// A displayed revolution represents one second at rated load. This is only
/// interpolation of paid work. It never runs machinery or fills a buffer.
public final class SteamMotion {
    private static final int PER_TURN_J = Electrical.STEAM_W;
    private SteamMotion() {}
    private static final int STAMP_MASK = 0x3FFF;

    /// Use the same number of turns per joule on the instrument and the real rotor.
    public static float turns(float spentFraction) {
        return Math.clamp(spentFraction, 0f, 1f) * (Electrical.STEAM_BATCH_J / (float) PER_TURN_J);
    }

    /// Active only for the half-second after a real debit from the internal water tank.
    /// The wrap-safe mark changes twice per charge, not on every open-menu tick.
    public static int feedStamp(long tick, long paidAt) {
        return paidAt < 0 || tick < paidAt || tick - paidAt >= PowerWindow.TICKS
                ? 0 : ((int) paidAt & STAMP_MASK) + 1;
    }

    /// One means a fully cleared glass; a late observer never starts the slug over.
    public static float feedProgress(double now, int mark) {
        if (mark <= 0 || mark > STAMP_MASK + 1) return 1;
        int elapsed = (int) ((long) now - (mark - 1)) & STAMP_MASK;
        return Math.clamp((elapsed + (float)(now - (long) now)) / PowerWindow.TICKS, 0f, 1f);
    }

    /// Carry an unfinished stroke forward when another consumer draws mid-window.
    /// Fields are bounded even when clients load a stale or malformed update.
    public static int stroke(int previousJ, long ticks, int deliveredJ) {
        if (ticks < 0 || ticks >= PowerWindow.TICKS) previousJ = 0;
        int unapplied = Math.round(outstanding(previousJ, ticks));
        return Math.clamp(unapplied + (long) Math.max(0, deliveredJ), 0, PER_TURN_J);
    }

    public static float radians(int remainingJ, int strokeJ, float ticksSinceDraw) {
        float spent = Electrical.STEAM_BATCH_J - Math.clamp(remainingJ, 0, Electrical.STEAM_BATCH_J);
        // Each boiler charge is a whole number of turns. Passing through empty
        // and firing the next charge cannot teleport a spoke across the dial.
        return (spent - outstanding(strokeJ, ticksSinceDraw)) * (2f * (float) Math.PI / PER_TURN_J);
    }

    /// Local drawing state only. Ease into a paid stroke over two ticks and
    /// spend its final two ticks coasting. At the next payment carry exactly
    /// the remaining angle AND its velocity, so a steady 8 kW supply does not
    /// stop and accelerate again at each dispatch boundary.
    public static final class Flywheel {
        private static final int RUN = PowerWindow.TICKS, RAMP = 2;
        private long paidAt;
        private int reserve = -1, stroke;
        private float start, speed;

        public float angle(long stamp, int remainingJ, int paidJ, float age) {
            return angle(stamp, remainingJ, paidJ, age, Electrical.STEAM_BATCH_J);
        }

        /// The turbine publishes a one-revolution cursor instead of a
        /// four-revolution boiler charge. Its seam must carry speed too.
        public float turbine(long stamp, int cursorJ, int paidJ, float age) {
            return angle(stamp, PER_TURN_J - cursorJ, paidJ, age, PER_TURN_J);
        }

        private float angle(long stamp, int remainingJ, int paidJ, float age, int period) {
            int next = Math.clamp(remainingJ, 0, period);
            int span = Math.clamp(paidJ, 0, PER_TURN_J);
            if (stamp != paidAt || next != reserve || span != stroke) {
                long dt = stamp - paidAt;
                int debit = Math.floorMod(reserve - next, period);
                float debt = span;
                float initial = 0;
                // Do not replay missed charges after a reload or a late packet.
                if (reserve >= 0 && dt >= 0 && dt < RUN + RAMP
                        && Math.round(outstanding(stroke, dt)) + debit == span) {
                    debt = left(dt) + debit;
                    initial = Math.min(velocity(dt), debt * (2f / RAMP));
                }
                // Area of the start ramp, steady interval and end ramp.
                start = initial;
                speed = Math.max(0, (debt - start * (RAMP * .5f)) / RUN);
                paidAt = stamp;
                reserve = next;
                stroke = span;
            }
            float spent = period - next - left(Math.max(0, age));
            return spent * (2f * (float) Math.PI / PER_TURN_J);
        }

        private float velocity(float t) {
            if (t < RAMP) return start + (speed - start) * (t / RAMP);
            return t <= RUN ? speed : speed * ((RUN + RAMP - t) / RAMP);
        }

        private float left(float t) {
            if (t >= RUN + RAMP) return 0;
            if (t > RUN) return .5f * velocity(t) * (RUN + RAMP - t);
            if (t >= RAMP) return speed * (RUN + .5f * RAMP - t);
            return speed * RUN + .5f * start * RAMP - .5f * (start + velocity(t)) * t;
        }
    }

    private static float outstanding(int strokeJ, float age) {
        return Math.clamp(strokeJ, 0, PER_TURN_J) * (1f - Math.clamp(age / PowerWindow.TICKS, 0f, 1f));
    }
}
