package io.github.tki_sor.veilmatics.simulation;

/// Positive-displacement register, not a tank. Counts the absolute volume through
/// one pipe once, even when ten receivers share a stroke or the flow reverses.
/// Water and lava keep independent partial doses when a line is repurposed.
public final class DoseRegister {
    public static final int HOLD_TICKS = 2;

    public enum Scale {
        QUARTER(250), BUCKET(1_000), FOUR(4_000), SIXTEEN(16_000);
        public final int millibuckets;
        Scale(int amount) { millibuckets = amount; }

        public Scale next() {
            return switch (this) {
                case QUARTER -> BUCKET;
                case BUCKET -> FOUR;
                case FOUR -> SIXTEEN;
                case SIXTEEN -> QUARTER;
            };
        }

        public static Scale of(int value) {
            for (var scale : values()) if (scale.millibuckets == value) return scale;
            return BUCKET;
        }
    }

    private Scale scale = Scale.BUCKET;
    private boolean molten;
    private int waterPart, lavaPart;
    private long water, lava, waiting;

    public Scale scale() { return scale; }
    public boolean molten() { return molten; }
    public int remainder() { return molten ? lavaPart : waterPart; }
    public long volume(boolean hot) { return hot ? lava : water; }
    public int part(boolean hot) { return hot ? lavaPart : waterPart; }
    public long pending() { return waiting; }
    public int comparator() { return remainder() * 16 / scale.millibuckets; }

    private static long advance(long counter, int delta) {
        return counter > Long.MAX_VALUE - delta ? Long.MAX_VALUE : counter + delta;
    }

    public void deliver(boolean hot, int amount) {
        if (amount <= 0) return;
        molten = hot;
        int size = scale.millibuckets;
        int partial = remainder() + amount % size;
        waiting = advance(waiting, amount / size + partial / size);
        if (hot) {
            lava = advance(lava, amount);
            lavaPart = partial % size;
        } else {
            water = advance(water, amount);
            waterPart = partial % size;
        }
    }

    /// Preserve completed beats. Changing the range starts a fresh measuring round.
    public void select(Scale next) {
        if (scale == next) return;
        scale = next;
        waterPart = lavaPart = 0;
    }

    public void rewind() {
        water = lava = waiting = 0;
        waterPart = lavaPart = 0;
        molten = false;
    }

    /// Each completed dose is clocked separately. Never merge a burst into a single edge.
    public boolean takeBeat() {
        if (waiting == 0) return false;
        waiting--;
        return true;
    }

    public void restore(Scale selected, long cold, long hot, int coldPart, int hotPart,
                        long beats, boolean lastHot) {
        scale = selected;
        water = Math.max(0, cold);
        lava = Math.max(0, hot);
        waterPart = Math.clamp(coldPart, 0, (int)Math.min(water, scale.millibuckets - 1));
        lavaPart = Math.clamp(hotPart, 0, (int)Math.min(lava, scale.millibuckets - 1));
        waiting = Math.clamp(beats, 0, water / Scale.QUARTER.millibuckets + lava / Scale.QUARTER.millibuckets);
        molten = lastHot;
    }
}
