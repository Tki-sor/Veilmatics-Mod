package io.github.tki_sor.veilmatics.simulation;

/// One paid pair, two independent receiving bays. A tap can change an
/// outlet in flight, but can never put a receipt back on the moving shoe.
/// No world, inventory, or power data participates in this drawing.
public final class OutfeedTrial {
    public static final int STROKE = 8;
    public static final int RETRY = 5;
    public static final int CYAN = 1, COPPER = 2;
    private static final int BOTH = CYAN | COPPER;
    private static final Load PAIR = new Load(BOTH, 0, 0, false, false);

    public record Load(int wings, int cyan, int copper, boolean crossing, boolean held) {
        public boolean empty() { return wings == 0; }
        public int received(int side) { return side == CYAN ? cyan : copper; }

        private Load release(int full, boolean coupled) {
            int open = BOTH ^ full;
            int accepted = coupled && wings == BOTH && full != 0 ? 0 : wings & open;
            int rest = wings ^ accepted;
            // A stalled singleton can only change sides on a new check,
            // with another entire crossing before the replacement handoff.
            boolean divert = rest != 0 && !coupled && open != 0;
            return new Load(divert ? rest ^ BOTH : rest,
                    cyan + (accepted & CYAN), copper + ((accepted & COPPER) >>> 1),
                    divert || crossing && rest != 0, !divert && rest != 0);
        }
    }

    public record Frame(Load load, double stroke) {}

    private final Load start, turn, end;
    private final int first, ticks, full;
    private final boolean coupled;

    public OutfeedTrial(int full, boolean coupled) { this(PAIR, full, coupled); }

    private OutfeedTrial(Load initial, int full, boolean coupled) {
        this.full = full & BOTH;
        this.coupled = coupled;
        start = initial;
        first = start.held() ? RETRY : STROKE;
        turn = start.release(this.full, coupled);
        boolean crossing = !turn.held() && !turn.empty();
        ticks = first + (crossing ? STROKE : 0);
        end = crossing ? turn.release(this.full, coupled) : turn;
    }

    public int full() { return full; }
    public boolean coupled() { return coupled; }
    public int first() { return first; }
    public int ticks() { return ticks; }

    public Frame frame(double phase) {
        if (phase >= 1) return new Frame(end, 1);
        double tick = Math.max(0, phase) * ticks;
        if (tick >= first && first < ticks) return new Frame(turn, (tick - first) / STROKE);
        return new Frame(start, start.held() ? 1 : tick / first);
    }

    /// Retain the ongoing stroke (including a crossing) and its precise
    /// progress. A jam schedules the next five-tick check from a standstill.
    public record Resume(OutfeedTrial trial, double phase) {}

    public Resume change(double phase, int mask, boolean pair) {
        var live = frame(phase);
        if (live.load().empty()) return new Resume(new OutfeedTrial(mask, pair), 0);
        var next = new OutfeedTrial(live.load(), mask, pair);
        double elapsed = phase >= 1 ? 0 : phase * ticks;
        if (elapsed >= first) elapsed -= first;
        return new Resume(next, Math.clamp(elapsed / next.ticks(), 0, 1));
    }
}
