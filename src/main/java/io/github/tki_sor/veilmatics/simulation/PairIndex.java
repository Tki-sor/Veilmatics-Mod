package io.github.tki_sor.veilmatics.simulation;

/// Index plate on a two-inlet feeder. In automatic mode the tooth points at the
/// preferred inlet; a solitary feed need not wait for a partner. In ratio mode
/// each tooth permits exactly one delivery. No inventory or future credits.
public record PairIndex(int brass, int enamel, int tooth) {
    public static final PairIndex AUTO = new PairIndex(0, 0, 0);
    private static final int MAX = 99;

    public PairIndex {
        if (brass <= 0 || enamel <= 0 || brass > MAX || enamel > MAX) brass = enamel = 0;
        tooth = Math.floorMod(tooth, brass == 0 ? 2 : brass + enamel);
    }

    public boolean automatic() {
        return brass == 0;
    }

    /// Place the scarcer reagent first, then spread it evenly among the workpieces.
    /// 8 : 1 gives one charged cell and eight plates; 2 : 2 alternates throughout.
    public boolean brassNext() {
        if (automatic()) return tooth == 0;
        int period = brass + enamel;
        int rare = Math.min(brass, enamel);
        boolean drawRare = Math.ceilDiv((tooth + 1) * rare, period) > Math.ceilDiv(tooth * rare, period);
        return drawRare == (brass <= enamel);
    }

    public PairIndex delivered(boolean fromBrass) {
        if (automatic()) return new PairIndex(0, 0, fromBrass ? 1 : 0);
        return fromBrass == brassNext() ? new PairIndex(brass, enamel, tooth + 1) : this;
    }

    public PairIndex set(boolean brassSide, int n) {
        n = Math.clamp(n, 1, MAX);
        return brassSide ? new PairIndex(n, Math.max(1, enamel), 0)
                : new PairIndex(Math.max(1, brass), n, 0);
    }

    public PairIndex next(boolean brassSide) {
        int current = brassSide ? brass : enamel;
        int n = current <= 3 ? current + 1 : current < 8 ? 8 : current < 16 ? 16 :
                current < 32 ? 32 : current < 64 ? 64 : 1;
        return set(brassSide, n);
    }

    public int packed() {
        return brass | enamel << 7 | tooth << 14;
    }

    public static PairIndex unpack(int bits) {
        return new PairIndex(bits & 127, bits >>> 7 & 127, bits >>> 14 & 255);
    }
}
