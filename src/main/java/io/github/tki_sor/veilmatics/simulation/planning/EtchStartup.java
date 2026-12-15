package io.github.tki_sor.veilmatics.simulation.planning;

/// First shipment through a copper refinery feeding a bank of etchers. Both
/// operations take one beat and share a transfer buffer. New ingots can only
/// be consumed on the next beat. Each bank stops after the ordered quantity,
/// leaving a preloaded buffer replenished for the next shipment.
public record EtchStartup(int refiners, int etchers, double beatSeconds, long quantity) {
    public EtchStartup {
        if (refiners < 0 || etchers < 0 || !Double.isFinite(beatSeconds) || beatSeconds <= 0
                || quantity <= 0 || quantity > Long.MAX_VALUE / 2)
            throw new IllegalArgumentException("Invalid work order");
    }

    public record Snapshot(long ingots, long crystals, long inTransit) {}

    /// A one-beat float, reusable rather than a recurring material cost.
    public long preload() {
        return Math.min(quantity, Math.min(refiners, etchers));
    }

    public long beatsAt(double seconds) {
        double beats = Math.max(0, seconds) / beatSeconds;
        return (long) Math.floor(beats + 8 * Math.ulp(beats));
    }

    private long output(int machines, long beats) {
        if (machines == 0 || beats <= 0) return 0;
        return beats >= Math.ceilDiv(quantity, machines) ? quantity : beats * machines;
    }

    public Snapshot after(long beats, boolean loaded) {
        long stock = loaded ? preload() : 0;
        long ingots = output(refiners, beats);
        /// A faster refinery cannot recover the etcher's lost first beat.
        long crystals = output(Math.min(refiners, etchers), loaded || beats <= 0 ? beats : beats - 1);
        return new Snapshot(ingots, crystals, stock + ingots - crystals);
    }

    /// Elapsed time until the order is complete and the buffer is restored.
    public double completion(boolean loaded) {
        if (refiners == 0 || etchers == 0) return Double.POSITIVE_INFINITY;
        long beats = Math.ceilDiv(quantity, Math.min(etchers, refiners)) + (loaded ? 0 : 1);
        return beats * beatSeconds;
    }
}
