package io.github.tki_sor.veilmatics.simulation.planning;

import static io.github.tki_sor.veilmatics.simulation.Electrical.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

/// Close the pump → boiler → power → pump loop per burn, before sizing the acyclic line.
/// A grid-fed pump draws from gross generation. Condensing only recirculates the boiler feed;
/// the process still needs fresh water. This is a running balance, not a cold-start guarantee.
public record SteamSupply(boolean condense, Drive drive) {
    public enum Drive { SHAFT, ELECTRIC, HAND }

    public boolean electricPump() { return drive == Drive.ELECTRIC; }
    public boolean manual() { return drive == Drive.HAND; }

    public int netJoules() {
        return STEAM_BATCH_J - (condense ? 0 : pumpingJoules(STEAM_MB));
    }

    public int pumpingJoules(int millibuckets) {
        return electricPump() ? Math.multiplyExact(millibuckets, PUMP_J_PER_MB) : 0;
    }

    public double pumpWatts(double millibucketsPerSecond) {
        return electricPump() ? millibucketsPerSecond * PUMP_J_PER_MB : 0;
    }

    /// The hand-fed fill must be rounded at each tank, not at the river.
    public static long buckets(long cycles, int machines) {
        if (cycles == 0) return 0;
        int tanks = Math.max(1, machines);
        long base = cycles / tanks, extra = cycles % tanks;
        long small = Math.ceilDiv(base * ELECTROLYSIS_MB, BUCKET_MB);
        long large = Math.ceilDiv((base + 1) * ELECTROLYSIS_MB, BUCKET_MB);
        return small * (tanks - extra) + large * extra;
    }
}
