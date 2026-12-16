package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.List;

/// Six test ingots along one uniformly driven run. The receiver was built first:
/// each segment can pass its load into a space that opened immediately downstream this tick.
public record BeltTrial(int source, int moving, int waiting, int delivered, boolean full) {
    public static final int LENGTH = 5;
    public static final int INGOTS = 6;
    public static final int RELEASE = 10;
    public static final int STEPS = 18;
    private static final List<BeltTrial> CLEAR = trace(false);
    private static final List<BeltTrial> QUEUED = trace(true);

    public static int ticks(boolean fast) { return STEPS * BeltTransfer.stepTicks(fast); }

    public static BeltTrial at(double phase, boolean queued) {
        // A scrubbed phase is stored as a float. Snap exact tick boundaries back up after conversion.
        return (queued ? QUEUED : CLEAR).get(Math.clamp((int) (phase * STEPS + 1e-6), 0, STEPS));
    }

    private static List<BeltTrial> trace(boolean queued) {
        var frames = new ArrayList<BeltTrial>(STEPS + 1);
        var line = new BeltTrial(INGOTS, 0, 0, 0, queued);
        frames.add(line);
        for (int beat = 1; beat <= STEPS; beat++) {
            line = line.advance(queued && beat < RELEASE);
            frames.add(line);
        }
        return List.copyOf(frames);
    }

    private BeltTrial advance(boolean nextFull) {
        int held = moving | waiting;
        boolean take = source > 0 && (held & 1) == 0;
        int sent = take ? 1 : 0;
        int received = delivered;
        for (int end = 1 << (LENGTH - 1), segment = end; segment != 0; segment >>= 1) {
            if ((held & segment) == 0) continue;
            if (segment == end) {
                if (full) continue;
                received++;
            } else {
                if ((held & (segment << 1)) != 0) continue;
                sent |= segment << 1;
            }
            held &= ~segment;
        }
        return new BeltTrial(take ? source - 1 : source, sent, held, received, nextFull);
    }
}
