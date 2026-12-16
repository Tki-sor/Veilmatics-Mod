package io.github.tki_sor.veilmatics.simulation;

/// Hand-cranked, seekable replay of a real pair of ports: the infuser touches
/// the west shoe and the generator touches the east one. Distinguish charge
/// inside the generator from cells still on the wheel. A fill and a delivery
/// are never booked against the same socket in the same half-second.
public final class MoonBench {
    public static final int REST = PowerWindow.TICKS;
    public static final int CYCLE = MoonCycle.cellChargeTicks();
    private static final int WEST = 3, EAST = 1;

    private MoonBench() {}

    public static int watts(boolean high) {
        return high ? Electrical.CELL_W : Electrical.CELL_W / 2;
    }

    public static int dawn(int seats) { return seats * CYCLE; }

    public static int discharge(int seats, boolean high) {
        return seats * Electrical.CELL_BATCH_J * Electrical.TICKS_PER_SECOND / watts(high);
    }

    public static int duration(int seats, boolean high) {
        return dawn(seats) + discharge(seats, high) + REST;
    }

    public record State(int wheel, int reserveJ, int paidJ, int light, int elapsed, int stroke, boolean night) {
        public int remainingJ() { return PhaseWheel.charged(wheel) * Electrical.CELL_BATCH_J + reserveJ; }
        public double coast(double partial) {
            double u = Math.clamp((stroke + partial) / PhaseWheel.RATCHET_TICKS, 0, 1);
            return 1 - u*u*(3 - 2*u);
        }
    }

    public static State read(int seats, boolean high, int tick) {
        if (seats <= 0 || seats > PhaseWheel.SEATS) throw new IllegalArgumentException("Unknown seat count");
        tick = Math.clamp(tick, 0, duration(seats, high));
        int full = Math.min(seats, tick / CYCLE), first = dawn(seats);
        int wheel = (1 << seats) - 1;
        for (int i = 0; i < full; i++) wheel = PhaseWheel.index(wheel, WEST, true, false);
        int spentTicks = Math.clamp(tick - first, 0, discharge(seats, high));
        int paid = (spentTicks / PowerWindow.TICKS) * PowerWindow.TICKS * watts(high) / Electrical.TICKS_PER_SECOND;
        int taken = Math.ceilDiv(paid, Electrical.CELL_BATCH_J);
        for (int i = 0; i < taken; i++) wheel = PhaseWheel.index(wheel, EAST, false, false);
        int stroke = taken > 0
                ? tick - first - PowerWindow.TICKS - discharge(taken - 1, high)
                : full > 0 ? tick - full * CYCLE : PhaseWheel.RATCHET_TICKS;
        int light = tick < first ? (tick % CYCLE) / MoonCycle.STEP : 0;
        return new State(wheel, taken * Electrical.CELL_BATCH_J - paid, paid, light,
                tick < first ? tick : spentTicks, stroke, tick < first);
    }
}
