package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.server.SwageBlock;

/// Whole-ore orders for one wet table feeding a pair of open swage dies.
/// There is no assumption that a player's actual warehouse is reachable.
public final class MineralOrder {
    public static final int LIMIT = 64, TARGET = 32;
    private static final int RICH = MineCycle.MAIN_NUGGETS;
    private static final int LEAN = MineCycle.SECONDARY_NUGGETS;
    private static final int PER = SwageBlock.PIECES;

    public record Lane(int initial, int target, int stock, int raw, int grains) {
        public int bars() { return grains / PER; }
        public int carry() { return grains % PER; }
        public boolean ready() { return bars() >= target; }
    }

    public record Batch(Lane iron, Lane copper) {
        public boolean feasible() { return iron.ready() && copper.ready(); }
        public int washes() { return iron.raw + copper.raw; }
        public int strokes() { return iron.bars() + copper.bars(); }
        public int water() { return washes() * RiffleBlock.WASH_MB; }
        public int joules() { return washes() * RiffleBlock.WORK_J + strokes() * SwageBlock.WORK_J; }
    }

    /// Minimise total washes, then favour fewer surplus ingots and a level
    /// draw on the two stocks. At fixed iron, copper can fill either deficit,
    /// so its smallest valid count follows from two ceiling divisions.
    /// If even both full stocks cannot meet demand, report their joint ceiling.
    public static Batch plan(int iron, int copper, int openIron, int openCopper, int maxIron, int maxCopper) {
        check(iron, TARGET);
        check(copper, TARGET);
        check(openIron, PER);
        check(openCopper, PER);
        check(maxIron, LIMIT);
        check(maxCopper, LIMIT);
        int bestI = maxIron, bestC = maxCopper, bestTotal = Integer.MAX_VALUE;
        int bestCount = Integer.MAX_VALUE, bestBias = Integer.MAX_VALUE;
        for (int i = 0; i <= maxIron && i <= bestTotal; i++) {
            int c = Math.max(0, Math.max(
                    Math.ceilDiv(PER * iron - openIron - RICH * i, LEAN),
                    Math.ceilDiv(PER * copper - openCopper - LEAN * i, RICH)));
            if (c > maxCopper || i + c > bestTotal) continue;
            int count = grains(openIron, i, c) / PER + grains(openCopper, c, i) / PER;
            int bias = Math.abs(i - c);
            if (i + c == bestTotal && (count > bestCount || count == bestCount && bias >= bestBias)) continue;
            bestTotal = i + c;
            bestCount = count;
            bestBias = bias;
            bestI = i;
            bestC = c;
        }
        return new Batch(new Lane(openIron, iron, maxIron, bestI, grains(openIron, bestI, bestC)),
                new Lane(openCopper, copper, maxCopper, bestC, grains(openCopper, bestC, bestI)));
    }

    private static int grains(int initial, int main, int tail) {
        return initial + RICH * main + LEAN * tail;
    }

    private static void check(int n, int high) {
        if (n < 0 || n > high) throw new IllegalArgumentException("quantity outside trial bounds");
    }

    private MineralOrder() {}
}
