package io.github.tki_sor.veilmatics.simulation;

/// Counterweight trial. Two identical orders can ride opposed, or be
/// released one after the other. Waiting at a dock charges no work.
public record RopeRun(RopeSpan line, int forward, int back, boolean separate) {
    public RopeRun {
        if (forward <= 0 || forward > 64 || back <= 0 || back > 64)
            throw new IllegalArgumentException("Both warehouses must request material");
    }

    public int arrivalTicks() {
        // Pay a stroke before it moves. The next departure needs one more
        // drive period, but the final delivery is already visible on landing.
        return (line.strokes() * (separate ? 2 : 1) + (separate ? 1 : 0)) * RopeSpan.PERIOD;
    }

    public int joules() {
        return separate ? line.energyJ(forward, 0) + line.energyJ(0, back) : line.energyJ(forward, back);
    }

    public int savedJ() {
        return line.energyJ(forward, 0) + line.energyJ(0, back) - line.energyJ(forward, back);
    }

    public record Flight(double outward, boolean firstLoaded, boolean secondLoaded, boolean docked,
                         boolean returning, int spentJ) {}

    public Flight sample(double fraction) {
        int n = line.strokes();
        double stroke = Math.clamp(fraction, 0, 1) * arrivalTicks() / RopeSpan.PERIOD;
        boolean returning = separate && stroke >= n + 1;
        double leg = returning ? stroke - n - 1 : stroke;
        boolean docked = leg >= n;
        int work = separate ? (returning ? line.energyJ(0, back) : line.energyJ(forward, 0))
                : line.energyJ(forward, back);
        int paid = returning ? line.energyJ(forward, 0) : 0;
        paid += Math.min((int) leg + 1, n) * work / n;
        double distance = line.distance(leg);
        return new Flight(returning ? line.run() - distance : distance,
                !returning && !docked, (!separate || returning) && !docked, docked, returning, paid);
    }
}
