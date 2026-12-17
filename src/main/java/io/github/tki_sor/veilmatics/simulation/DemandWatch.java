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
    private int peak, reading, strip, run;
    private boolean shed, reserve, incomplete;

    /// A storage tap uses the very same dial sweep, not a cable power reading.
    public int reading() { return reading; }
    public int watts() { return reserve ? 0 : reading; }
    public boolean reserve() { return reserve; }
    public boolean incomplete() { return incomplete; }
    public static int percent(int dial) { return dial * 100 / MAX; }
    public int peak() { return peak; }
    public int notch() { return notch; }
    public int threshold() { return threshold(notch, reserve); }

    public static int threshold(int notch, boolean reserve) {
        if (!reserve) return notch * STEP;
        return MAX / 100 * switch (notch) {
            case 1 -> 10;
            case 2 -> 25;
            case 3 -> 50;
            default -> 75;
        };
    }
    public int strip() { return strip; }
    public int comparator() { return (15 * reading + MAX - 1) / MAX; }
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

    void startStrip(int setting, int entry, boolean storage) {
        restore(setting, storage ? MAX : 0, entry >= ON, storage);
        incomplete = false;
        run = shed ? entry - ON : entry;
    }

    public void clearPeak() { if (!incomplete) peak = reading; }

    public void restore(int setting, int witness, boolean tripped) {
        restore(setting, witness, tripped, false);
    }

    public void restore(int setting, int witness, boolean tripped, boolean storage) {
        reserve = incomplete = storage;
        notch = Math.clamp(setting, 1, 4);
        peak = Math.clamp(witness, 0, MAX);
        shed = tripped;
        strip = reading = run = 0;
    }

    public void sample(int deliveredW) {
        if (reserve) restore(notch, 0, false);
        if (deliveredW < 0) {
            // Loss of the conductor is not an instruction to hold a circuit off.
            reading = strip = run = 0;
            shed = false;
            return;
        }
        reading = Math.min(MAX, deliveredW);
        peak = Math.max(reading, peak);
        advance(shed ? reading <= threshold() - STEP / 2 : reading >= threshold());
    }

    /// The red mark protects a percentage of the *chosen refill target*.
    /// If a bank crosses a sleeping chunk, hold the contact rather than
    /// counting missing cells as a brownout or starting a spurious recovery.
    public void sampleReserve(int heldJ, int targetJ) {
        if (!reserve) restore(notch, MAX, false, true);
        incomplete = targetJ <= 0;
        if (incomplete) {
            run = 0;
            return;
        }
        long value = Math.clamp(heldJ, 0, targetJ) * (long) MAX;
        reading = (int) (value / targetJ);
        peak = Math.min(peak, reading);
        long line = (long) threshold() * targetJ;
        advance(shed ? value >= line + (long) (MAX / 10) * targetJ : value <= line);
    }

    private void advance(boolean crossing) {
        strip = strip << 4 | comparator();
        if (crossing) {
            if (++run >= (shed ? OFF : ON)) {
                shed = !shed;
                run = 0;
            }
        } else run = 0;
    }

    /// Samples are nibbles, newest in the least significant, with an
    /// independent full-resolution drag hand and instantaneous needle.
    public long face() {
        return Integer.toUnsignedLong(strip) | (long) reading << 32 | (long) peak << 45 | (long) (notch - 1) << 58
                | (reserve ? 1L << 60 : 0) | (incomplete ? 1L << 61 : 0);
    }

    public void receive(long face) {
        reserve = (face & 1L << 60) != 0;
        incomplete = (face & 1L << 61) != 0;
        strip = (int) face;
        reading = Math.min(MAX, (int) (face >>> 32) & 8191);
        peak = Math.min(MAX, (int) (face >>> 45) & 8191);
        notch = 1 + ((int) (face >>> 58) & 3);
    }
}
