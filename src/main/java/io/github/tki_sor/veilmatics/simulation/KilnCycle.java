package io.github.tki_sor.veilmatics.simulation;

/// One firebox and up to six physically independent retorts. A charge can
/// start short when a feeder runs dry. A lit fire is never paid for twice.
public record KilnCycle(int retained, int timber, boolean bridge, boolean fuel) {
    public static final int TICKS = 240;
    public static final int LOGS_PER_FUEL = 8;
    public static final int LOGS_PER_BRIDGE = 4;
    public static final int SOCKETS = 6, MAX_LOAD = 1 + SOCKETS;
    public static final int MAX_HEAT = LOGS_PER_FUEL - 1;

    public KilnCycle {
        if (retained < 0 || retained > MAX_HEAT || timber < 0 || timber > MAX_LOAD)
            throw new IllegalArgumentException("Invalid kiln load");
    }

    public boolean recover() { return retained < timber && bridge; }
    public boolean ignite() { return retained < timber && !bridge && fuel; }
    private int available() {
        return retained + (recover() ? LOGS_PER_BRIDGE : ignite() ? LOGS_PER_FUEL : 0);
    }
    public int count() { return Math.min(timber, available()); }
    public int left() { return available() - count(); }

    /// Close only the occupied doors. A spare cell can be moved while
    /// the older charge finishes; a used one has to be put back first.
    public int occupied(int sockets) {
        int selected = 0;
        for (int i = 1; i < count(); i++) {
            selected |= Integer.lowestOneBit(sockets);
            sockets &= sockets - 1;
        }
        return selected;
    }

    public static int stage(int progress, int mask, boolean recovered) {
        return mask | (progress << SOCKETS) | (recovered ? 1 << 14 : 0);
    }
    public static int elapsed(int stage) { return (stage >>> SOCKETS) & 255; }
    public static int sockets(int stage) { return stage & 63; }
    public static boolean recovered(int stage) { return (stage & (1 << 14)) != 0; }

    public static int fullRate(int extra) {
        return (extra + 1) * 60 * Electrical.TICKS_PER_SECOND / TICKS;
    }
}
