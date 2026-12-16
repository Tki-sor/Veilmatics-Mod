package io.github.tki_sor.veilmatics.simulation;

/// Mechanical demand relay. Use successive *completed* half-seconds, not
/// requests or the nominal label of a connected machine. A single motor
/// inrush leaves a witness mark but cannot shed another line.
public final class DemandWatch {
    public static final int MAX = Electrical.CABLE_W;
    public static final int HISTORY = 8;
    private static final int STEP = MAX / 4;
    private static final int ON = 2, OFF = 6;
    private int notch = 3;
    private int peak, watts, strip, run;
    private boolean shed;

    public int watts() { return watts; }
    public int peak() { return peak; }
    public int notch() { return notch; }
    public int threshold() { return notch * STEP; }
    public int strip() { return strip; }
    public int comparator() { return (15 * watts + MAX - 1) / MAX; }
    public boolean shed() { return shed; }

    public void turn() { setNotch(notch % 4 + 1); }

    public void setNotch(int value) {
        if (value < 1 || value > 4 || notch == value) return;
        notch = value;
        run = 0;
    }

    // Two possible pickup positions and six return positions. Keep the
    // ratchet entering an excerpt: starting it at zero can invert every
    // contact on a ten-second strip sitting inside the deadband.
    int ratchet() { return shed ? ON + run : run; }

    void startStrip(int setting, int entry) {
        restore(setting, 0, entry >= ON);
        run = shed ? entry - ON : entry;
    }

    public void clearPeak() { peak = watts; }

    public void restore(int setting, int witness, boolean tripped) {
        notch = Math.clamp(setting, 1, 4);
        peak = Math.clamp(witness, 0, MAX);
        shed = tripped;
        strip = watts = run = 0;
    }

    public void sample(int deliveredW) {
        if (deliveredW < 0) {
            // Loss of the conductor is not an instruction to hold a circuit off.
            watts = strip = run = 0;
            shed = false;
            return;
        }
        watts = Math.min(MAX, deliveredW);
        peak = Math.max(watts, peak);
        strip = strip << 4 | comparator();
        if (shed ? watts <= threshold() - STEP / 2 : watts >= threshold()) {
            if (++run >= (shed ? OFF : ON)) {
                shed = !shed;
                run = 0;
            }
        } else run = 0;
    }

    /// Samples are nibbles, newest in the least significant, with an
    /// independent full-resolution drag hand and instantaneous needle.
    public long face() {
        return Integer.toUnsignedLong(strip) | (long) watts << 32 | (long) peak << 45 | (long) (notch - 1) << 58;
    }

    public void receive(long face) {
        strip = (int) face;
        watts = Math.min(MAX, (int) (face >>> 32) & 8191);
        peak = Math.min(MAX, (int) (face >>> 45) & 8191);
        notch = 1 + ((int) (face >>> 58) & 3);
    }
}
