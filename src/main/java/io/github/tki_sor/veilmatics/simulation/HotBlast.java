package io.github.tki_sor.veilmatics.simulation;

/// A coal charge pays for a fixed number of casts at the height where
/// it was lit. Changing the stack changes the next charge, never this one.
public record HotBlast(int courses, boolean gentle) {
    public static final int MAX = 3;
    public static final int WORK_J = 1_000, WATER_MB = 125;
    public static final int MAX_CREDIT = 11;
    public static final int IRON = 128, COPPER = 256, METAL = IRON | COPPER,
            POURED = 512, DROP = 1024, GENTLE = 2048, CRUSHED = 16384;
    public static final HotBlast COLD = new HotBlast(0, false);

    public HotBlast {
        if (courses < 0 || courses > MAX + 1) throw new IllegalArgumentException("Blast column out of bounds");
    }

    public boolean ready() { return courses > 0 && courses <= MAX; }
    public int ticks() { return !ready() ? 0 : gentle ? 40 : 40 >> (courses - 1); }
    public int watts() { return ready() ? 20 * WORK_J / ticks() : 0; }
    public int perMinute() { return ready() ? 1_200 / ticks() : 0; }
    public int castsPerFuel() { return ready() ? 6 + 2 * courses : 0; }

    public int afterCast(int credit) {
        if (!ready() || credit < 0 || credit > MAX_CREDIT) throw new IllegalStateException("Unlit blast furnace");
        return (credit == 0 ? castsPerFuel() : credit) - 1;
    }

    public int pack(int credit, int material, boolean paid, boolean upper) {
        return courses | Math.clamp(credit, 0, MAX_CREDIT) << 3 | material & (METAL | CRUSHED)
                | (paid ? POURED : 0) | (upper ? DROP : 0) | (gentle ? GENTLE : 0);
    }

    public static int credit(int code) { return Math.min(MAX_CREDIT, code >>> 3 & 15); }
    public static HotBlast read(int code) {
        return new HotBlast(Math.min(MAX + 1, code & 7), (code & GENTLE) != 0);
    }
}
