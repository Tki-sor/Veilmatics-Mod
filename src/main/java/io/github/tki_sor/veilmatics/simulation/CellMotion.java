package io.github.tki_sor.veilmatics.simulation;

/// A cell pays in discrete windows. Animate only already-paid work. A successful
/// delivery resets the charge to zero and gives its final window to the ejector.
/// No wall-clock or per-observer start time: joining mid-cycle shows the same plate.
public final class CellMotion {
    private CellMotion() {}

    public static float phase(boolean active, boolean boosted, int storedJ, long sinceSample, float partialTick) {
        return electric(active, boosted, storedJ, Electrical.ELECTROLYSIS_J, sinceSample, partialTick);
    }

    public static float parked(boolean boosted, int storedJ) {
        return parked(boosted, storedJ, Electrical.ELECTROLYSIS_J);
    }

    /// The last stroke belongs to hand-off. A short payment may reach 3,999 J
    /// without releasing an item; restoring power must never rewind the tray.
    static float parked(boolean boosted, int storedJ, int costJ) {
        float stop = 1 - PowerWindow.TICKS / (float) Electrical.workshopTicks(boosted);
        return Math.clamp(storedJ / (float) costJ, 0, stop);
    }

    static float electric(boolean active, boolean boosted, int storedJ, int costJ, long age, float partial) {
        if (!active) return 0;
        int period = Electrical.workshopTicks(boosted);
        if (storedJ == 0) return phase(true, period, 1, age, partial);
        int deposit = costJ * PowerWindow.TICKS / period;
        float start = parked(boosted, storedJ - deposit, costJ);
        float end = parked(boosted, storedJ, costJ);
        float elapsed = Math.clamp((age + partial) / PowerWindow.TICKS, 0f, 1f);
        return start + (end - start) * elapsed;
    }

    static float phase(boolean active, int period, float paid, long sinceSample, float partialTick) {
        if (!active) return 0;
        float covered = Math.clamp(paid, 0, 1);
        float slice = Math.min(covered, PowerWindow.TICKS / (float) period);
        float elapsed = Math.clamp((sinceSample + partialTick) / PowerWindow.TICKS, 0f, 1f);
        return Math.clamp(covered - (1 - elapsed) * slice, 0f, 1f);
    }

    public static float stroke(float phase) {
        return eased(phase, .10f, .28f) - eased(phase, .66f, .82f);
    }

    public static float current(float phase) {
        return eased(phase, .18f, .28f) - eased(phase, .66f, .78f);
    }

    public static float eject(float phase) { return eased(phase, .73f, .97f); }

    public static float surface(float level) {
        return level <= 0 ? 3.55f : 3.74f + 5.34f * Math.clamp(level, 0f, 1f);
    }

    /// The tips follow the meniscus. Even a single 250 mB batch must be
    /// submerged rather than sparking a block above the electrolyte.
    public static float electrodeY(float level, float phase) {
        float engaged = Math.clamp(surface(level) - 1.08f, 3.66f, 5.05f);
        return 10.75f + stroke(phase) * (engaged - 10.75f);
    }

    public static float trayY(float level, float phase) {
        float engaged = Math.clamp(surface(level) - .32f, 4.10f, 8.78f);
        return 10.86f + stroke(phase) * (engaged - 10.86f);
    }

    /// Relative to the same north-facing model used by CellEnvelope. These are
    /// public machine faces only, never item ids, filters, inventories or counts.
    public enum Port {
        FRONT(0, 0, -1), RIGHT(1, 0, 0), REAR(0, 0, 1),
        LEFT(-1, 0, 0), UP(0, 1, 0), DOWN(0, -1, 0);

        private static final Port[] PORTS = values();
        public static final int DEFAULT = FRONT.pack(RIGHT, false);
        public final int x, y, z;

        Port(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int pack(Port residue, boolean blockedResidue) {
            return ordinal() | residue.ordinal() << 3 | (blockedResidue ? 64 : 0);
        }

        private static Port unpack(int bits, Port fallback) {
            int index = bits & 7;
            return index < PORTS.length ? PORTS[index] : fallback;
        }

        public static Port product(int bits) { return unpack(bits, FRONT); }
        public static Port residue(int bits) { return unpack(bits >>> 3, RIGHT); }
        public static boolean blockedResidue(int bits) { return (bits & 64) != 0; }
        public static Port blocked(int bits) { return blockedResidue(bits) ? residue(bits) : product(bits); }
    }

    public static float eased(float t, float from, float to) {
        float p = Math.clamp((t - from) / (to - from), 0, 1);
        return p * p * (3 - 2 * p);
    }
}
