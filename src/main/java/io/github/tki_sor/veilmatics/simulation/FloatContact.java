package io.github.tki_sor.veilmatics.simulation;

/// The two dogs on a float rod move independently. Between them the last
/// contact stays shut, so a draw of one litre cannot chatter a reservoir pump.
public record FloatContact(int low, int high, boolean hot, boolean inverted) {
    public static final int STOPS = 16;
    public static final int INITIAL = 0, LOW = 1, HIGH = 2;
    public static final FloatContact FACTORY = new FloatContact(4, 12, false, false);

    public FloatContact {
        if (low < 0 || high > STOPS || low >= high) throw new IllegalArgumentException("crossed stops");
    }

    public FloatContact stop(boolean upper, int stop) {
        return upper ? new FloatContact(low, Math.clamp(stop, low + 1, STOPS), hot, inverted)
                : new FloatContact(Math.clamp(stop, 0, high - 1), high, hot, inverted);
    }

    public FloatContact reverse() { return new FloatContact(low, high, hot, !inverted); }
    public FloatContact swap() { return new FloatContact(low, high, !hot, inverted); }

    /// Low snaps down; high snaps up. One adjacent pair on a 1 B hot core
    /// can be 62.5 mB apart; use the very same integer trips on the readout.
    public int lowMb(int capacity) { return (int)((long)low * capacity / STOPS); }
    public int highMb(int capacity) { return (int)(((long)high * capacity + STOPS - 1) / STOPS); }
    public int latch(int prior, int amount, int capacity) {
        if (capacity <= 0) return INITIAL;
        if (amount >= highMb(capacity)) return HIGH;
        if (amount <= lowMb(capacity)) return LOW;
        return prior == HIGH || prior == LOW ? prior : INITIAL;
    }

    public boolean live(int latch) { return latch == (inverted ? LOW : HIGH); }

    /// Ten bounded bits. Never silently clamp an untrusted menu command.
    public int code() { return low | (high - 1) << 4 | (hot ? 256 : 0) | (inverted ? 512 : 0); }
    public static boolean valid(int code) { return code >>> 10 == 0 && (code & 15) <= (code >>> 4 & 15); }
    public static FloatContact decode(int code) {
        if (!valid(code)) return FACTORY;
        return new FloatContact(code & 15, 1 + (code >>> 4 & 15), (code & 256) != 0, (code & 512) != 0);
    }
}
