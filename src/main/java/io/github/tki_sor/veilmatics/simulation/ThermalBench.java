package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.Thermopile.*;

/// A single charge on the workbench. Power is demand, not a guessed fuel
/// burn rate. A probe may bring a sub-millibucket remainder from a real job.
public record ThermalBench(int waterMb, int lavaMb, int storedJ, int watts) {
    public static final int POT = ProcessWater.QUENCH_LAVA_MB;
    public static final int COLD = POT * WATER_PER_LAVA;
    public static final int QUICK = 20;

    public ThermalBench {
        waterMb = Math.clamp(waterMb, 0, COLD);
        lavaMb = Math.clamp(lavaMb, 0, POT);
        storedJ = Math.clamp(storedJ, 0, J_PER_MB - 1);
        watts = Math.clamp(watts, 0, RATED_W);
    }

    public int reserveJ() { return available(waterMb, lavaMb, storedJ); }
    public boolean active() { return watts > 0 && reserveJ() > 0; }
    public double seconds() { return watts == 0 ? Double.POSITIVE_INFINITY : (double) reserveJ() / watts; }

    public int ticks(boolean quick) {
        if (!active()) return 1;
        return Math.max(1, Math.ceilDiv(reserveJ() * Electrical.TICKS_PER_SECOND, watts * (quick ? QUICK : 1)));
    }

    /// Same discrete conversion as Thermopile.draw, accumulated across all bus
    /// windows before the cursor. No fractional fluid, even on a one-joule load.
    public ThermalBench at(double phase) {
        if (!active() || phase <= 0) return this;
        int spent = (int) Math.floor(Math.min(1, phase) * reserveJ());
        int hot = Math.ceilDiv(Math.max(0, spent - storedJ), J_PER_MB);
        return new ThermalBench(waterMb - hot * WATER_PER_LAVA, lavaMb - hot,
                storedJ + hot * J_PER_MB - spent, watts);
    }

    /// A full cauldron feeding two unreserved hot inlets. FluidLine serves
    /// the smaller deficit first. Equal receivers are visited in route order.
    public record Pour(int left, int right, boolean waterBranch, boolean filled) {
        public Pour {
            left = Math.clamp(left, 0, POT);
            right = Math.clamp(right, 0, POT);
        }

        public int room() { return 2 * POT - left - right; }
        public boolean open() { return filled && !waterBranch && room() >= POT; }
        public boolean leftFirst() { return left >= right; }

        public int firstShare() { return open() ? POT - Math.max(left, right) : 0; }

        public int leftShare() {
            if (!open()) return 0;
            return leftFirst() ? firstShare() : POT - firstShare();
        }

        public int rightShare() { return open() ? POT - leftShare() : 0; }
    }
}
