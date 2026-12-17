package io.github.tki_sor.veilmatics.simulation;

/// Counts physical pieces, not the number of articles inside a sealed case.
public final class RailBill {
    private RailBill() {}
    public static final int JOULES = 250;
    public static final int PERIOD = 10;
    public static final int DEFAULT = 5;

    public static int clamp(int dial) { return Math.clamp(dial, 0, 10); }
    public static int next(int dial) { return (clamp(dial) + 1) % 11; }
    public static int target(int dial) {
        return dial <= 0 ? 0 : 1 << (clamp(dial) - 1);
    }
    public static int stroke(int available, int room, int remaining) {
        return Math.clamp(Math.min(remaining, Math.min(available, room)), 0, 8);
    }
    public static int indication(int n, int target, boolean ready) {
        if (ready) return 15;
        return 1 + Math.clamp(13L * n / (target > 0 ? target : 64), 0, 13);
    }

    /// The index belongs to the upper arm, not to the cart manifest.
    public static int reserve(int click) {
        return click <= 0 ? 0 : 4 << Math.min(click, 5);
    }

    /// Select one allowance per visit. Loading leaves stock in the depot;
    /// delivery fills only up to the target. Zero removes the depot limit.
    public static int allowance(int requested, int reserve, int car, int depot) {
        if (requested > 0)
            return Math.max(0, Math.min(requested - car, depot - reserve));
        return reserve == 0 ? car : Math.max(0, Math.min(car, reserve - depot));
    }
}
