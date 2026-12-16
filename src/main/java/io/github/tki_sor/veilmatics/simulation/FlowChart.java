package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/// A finite, coordinate-free paper roll. Each tooth has one incoming and
/// one outgoing counter for each real face, in the game's direction order.
/// In and out may both be nonzero; never net them into a fictitious zero.
public record FlowChart(boolean hot, int ticks, List<Integer> counts) {
    public static final int PORTS = 6;
    public static final int STEP = PowerWindow.TICKS;
    public static final int SIZE = 40 * Electrical.TICKS_PER_SECOND / STEP;
    private static final int PITCH = PORTS * 2;
    public static final int CELLS = SIZE * PITCH;

    public FlowChart {
        counts = List.copyOf(counts);
    }

    public boolean valid() {
        if (ticks < 1 || ticks > STEP * SIZE || counts.size() != teeth() * PITCH) return false;
        for (int value : counts) if (value < 0) return false;
        return true;
    }

    public int teeth() { return Math.ceilDiv(ticks, STEP); }
    public int stop(int tooth) { return Math.min((tooth + 1) * STEP, ticks); }
    public int mb(int tooth, int port, boolean outward) {
        return counts.get(tooth * PITCH + port * 2 + (outward ? 1 : 0));
    }

    /// Read only inclusive tooth bounds. A partial last stroke contributes
    /// its actual duration and its actual count, not a projected mean.
    public record Span(long in, long out, int pulses, int dryTicks, int width) {
        public boolean blank() { return in == 0 && out == 0; }
    }

    public Span span(int first, int last, int port) {
        if (first > last || first < 0 || last >= teeth() || port < 0 || port >= PORTS)
            throw new IllegalArgumentException("No such section of the hydraulic roll");
        long inlet = 0, outlet = 0;
        int count = 0, dry = 0, gap = 0;
        for (int i = first; i <= last; ++i) {
            int a = mb(i, port, false), b = mb(i, port, true);
            inlet += a;
            outlet += b;
            if (a == 0 && b == 0) {
                gap += stop(i) - i * STEP;
                dry = Math.max(dry, gap);
            } else {
                count++;
                gap = 0;
            }
        }
        return new Span(inlet, outlet, count, dry, stop(last) - first * STEP);
    }

    /// Up to 3,840 bytes, only after the first receipt. No world scan and
    /// no work during an idle second. Stepping past a full turn is O(1)
    /// in elapsed time. Unloading starts a new *live* strip; only a clutch
    /// stop or paper copy is durable.
    public static final class Drum {
        private int[] bins;
        private long start, tooth, last;
        private boolean hot;

        public boolean blank() { return bins == null; }
        public void reset() { bins = null; }
        public boolean molten() { return hot; }

        private void step(long now) {
            long next = (now - start) / STEP;
            if (next - tooth >= SIZE) Arrays.fill(bins, 0);
            else for (long i = tooth + 1; i <= next; ++i) {
                int index = Math.floorMod(i, SIZE) * PITCH;
                Arrays.fill(bins, index, index + PITCH, 0);
            }
            tooth = next;
        }

        public void write(long now, int port, boolean outward, boolean lava, int mb) {
            if (mb <= 0 || port < 0 || port >= PORTS) return;
            if (bins == null || now < last || hot != lava) {
                bins = new int[CELLS];
                start = now;
                tooth = 0;
                hot = lava;
            } else step(now);
            last = now;
            int index = Math.floorMod(tooth, SIZE) * PITCH + 2 * port + (outward ? 1 : 0);
            int bound = Integer.MAX_VALUE - bins[index];
            bins[index] += Math.min(mb, bound);
        }

        public int teeth(long now) {
            return bins == null || now < last ? 0 : Math.clamp((now - start) / STEP + 1, 1, SIZE);
        }

        public FlowChart copy(long now) {
            int width = teeth(now);
            if (width == 0) throw new IllegalStateException("Unprimed hydraulic recorder");
            step(now);
            long first = tooth + 1 - width;
            var data = new ArrayList<Integer>(width * PITCH);
            for (int i = 0; i < width; ++i) {
                int index = Math.floorMod(first + i, SIZE) * PITCH;
                for (int j = 0; j < PITCH; ++j) data.add(bins[index + j]);
            }
            int ticks = Math.toIntExact(1 + now - start - first * STEP);
            return new FlowChart(hot, ticks, data);
        }
    }
}
