package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.simulation.FeedLimit.Channel;

/// The same 120/min two-station die fed by mixed bins, by dedicated
/// machines, or by two inlets competing for a shared recipe ingredient.
public final class FeedLimitTest {
    public static void main(String[] args) {
        var iron = new Channel(60_000, 3);
        var copper = new Channel(75_000, 12);
        var shaft = new Channel(75_000, 16);
        var open = new Channel(75_000, 31);
        int all = 31;
        var mixed = FeedLimit.measure(all, 2, 120_000, iron, open, open);
        check(mixed.ceiling() == 84_000 && mixed.channels() == 7 && mixed.pockets() == all, "mixed feed");
        var locked = FeedLimit.measure(all, 2, 120_000, iron, copper, shaft);
        check(locked.ceiling() == 60_000 && locked.channels() == 1 && locked.pockets() == 3, "dedicated arm");
        var pair = FeedLimit.measure(all, 2, 120_000, new Channel(40_000, 15), new Channel(60_000, 15), shaft);
        check(pair.ceiling() == 50_000 && pair.channels() == 3 && pair.pockets() == 15, "shared iron + copper");
        check(FeedLimit.measure(all, 2, 120_000, iron, copper).ceiling() == 0, "missing pocket");
        check(FeedLimit.measure(all, 2, 120_000, new Channel(300_000, all)).channels() == 0, "die limited");
        check(FeedLimit.measure(7, 1, 120_000, new Channel(100_000, 7)).ceiling() == 33_334, "round upper bound up");

        // Compare the inlet cuts with an independent 511 pocket-subset
        // search. Each side can cover arbitrary overlapping ingredient sets.
        var random = new java.util.Random(713528L);
        for (int trial = 0; trial < 4096; trial++) {
            int needed = 1 + random.nextInt(511);
            int count = 1 + random.nextInt(8);
            var lanes = new Channel[1 + random.nextInt(6)];
            for (int i = 0; i < lanes.length; i++)
                lanes[i] = new Channel(1_000 + random.nextInt(300_000), random.nextInt(512));
            int exact = 1_200_000;
            for (int sub = needed; sub != 0; sub = (sub - 1) & needed) {
                int sum = 0;
                for (var lane : lanes) if ((sub & lane.pockets()) != 0) sum += lane.capacity();
                exact = Math.min(exact, Math.ceilDiv(sum * count, Integer.bitCount(sub)));
            }
            check(FeedLimit.measure(needed, count, 1_200_000, lanes).ceiling() == exact, "pocket cut " + trial);
        }
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
}
