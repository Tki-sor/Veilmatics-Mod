package io.github.tki_sor.veilmatics.simulation;

/// A coal charge pays for a fixed number of casts at the height where
/// it was lit. Changing the stack changes the next charge, never this one.
public record HotBlast(int courses, boolean gentle) {
    public static final int MAX = 3;
    public static final int WORK_J = 1_000, WATER_MB = 125;
    public static final int MAX_CREDIT = 11;
    public static final int IRON = 128, COPPER = 256, METAL = IRON | COPPER,
            POURED = 512, DROP = 1024, GENTLE = 2048, CRUSHED = 16384;
    public static final int STEEL = IRON | COPPER;
    public static final int BANK_SHIFT = 16;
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

    /// Bits are ordered N/E/S/W from bottom to top. No inventory or animation
    /// clock travels with the shape, just the ducts which actually meet the stack.
    public static int banks(int word) { return word >>> BANK_SHIFT & 0xfff; }

    public record Load(HotBlast column, int stoves, int material) {
        public Load {
            if (stoves < 0 || stoves > MAX * 4) throw new IllegalArgumentException("Invalid stove count");
        }

        public boolean alloy() { return (material & METAL) == STEEL; }
        public boolean rich() { return (material & CRUSHED) != 0 && !alloy(); }
        public boolean bulk() { return stoves > 0; }
        public boolean canAlloy() { return size() >= 4; }
        public int size() { return stoves + 1; }
        public int output() { return size() + (rich() ? size() / 4 : 0); }
        public int waterMb() { return WATER_MB * (alloy() ? size() : Math.ceilDiv(size(), 2)); }
        public int workJ() { return !bulk() ? WORK_J : (alloy() ? 1800 : 600) * size(); }
        public int ticks() {
            if (!bulk() || !column.ready()) return column.ticks();
            int stroke = column.gentle() ? 4 : 5 - column.courses();
            return 10 * stroke * (alloy() ? 3 : 1);
        }
        public int watts() { return ticks() == 0 ? 0 : 20 * workJ() / ticks(); }
        public int perMinute() { return ticks() == 0 ? 0 : 1200 * output() / ticks(); }

        /// Four hot shares return one share of heat to the next charge. Steel
        /// needs fresh carbon, so a previously paid ore charge stays in reserve.
        public int heat() { return size() - size() / 4; }
        public int coal(int credit) { return alloy() ? Math.ceilDiv(size(), 4) : credit < heat() ? 1 : 0; }
        public int after(int credit) {
            if (alloy()) return credit;
            return credit + coal(credit) * column.castsPerFuel() - heat();
        }
    }

    public static Load load(int code) { return new Load(read(code), Integer.bitCount(banks(code)), code); }

    public static int credit(int code) { return Math.min(MAX_CREDIT, code >>> 3 & 15); }
    public static HotBlast read(int code) {
        return new HotBlast(Math.min(MAX + 1, code & 7), (code & GENTLE) != 0);
    }
}
