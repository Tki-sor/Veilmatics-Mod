package io.github.tki_sor.veilmatics.simulation;

/// The blue branch fills a working reserve in EACH connected machine.
/// The amber branch owns the rest of this half-second. Once the blue
/// line is primed, amber takes first draw and the blue side can top off
/// with any water left. A high crest never steals the other branch's head.
public final class WeirBalance {
    private WeirBalance() {}

    public static final int LAST = 3;

    public static int setting(int slot) {
        return switch (slot) {
            case 0 -> 250;
            case 2 -> 2000;
            case 3 -> 4000;
            default -> 1000;
        };
    }

    public static int shortfall(int capacity, int volume, int seat) {
        return Math.max(0, Math.min(capacity, seat) - volume);
    }

    public record Outlet(int room, int delta16) {
        private int take(int stock, int limit) {
            return HeadDrop.pass(stock, limit, room, delta16).movedMb();
        }
    }

    public record Split(int main, int spill, boolean priming) {
        public int total() { return main + spill; }
    }

    public static Split split(int stock, int available, Outlet main, Outlet spill, int missing) {
        int remaining = Math.min(HeadDrop.STROKE_MB, Math.min(available, stock));
        if (missing > 0 && spill.room() > 0) {
            // Fill only the unprimed intakes. Never double-insert into a
            // snapshot already consumed by the first leg of a transaction.
            int a = main.take(stock, Math.min(missing, remaining));
            int b = spill.take(stock - a, remaining - a);
            return new Split(a, b, true);
        }
        int b = spill.take(stock, remaining);
        int a = main.take(stock - b, remaining - b);
        return new Split(a, b, false);
    }
}
