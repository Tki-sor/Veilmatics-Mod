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

    /// The upper half of mounts holds the twelve actual winding locations.
    /// The menu and the process view need only their count. Reuse the unused
    /// bit below the duct map and three above, keeping old words valid.
    public static int equipment(int mounts) {
        if (mounts < 0) return 0;
        int count = Integer.bitCount(mounts >>> 12);
        return (mounts & 0xfff) << BANK_SHIFT | (count & 7) << 28 | (count & 8) << 12;
    }

    public static int coils(int word) { return word >>> 28 & 7 | word >>> 12 & 8; }

    public record Load(HotBlast column, int stoves, int material, int coils, int prepaid) {
        public Load(HotBlast column, int stoves, int material) { this(column, stoves, material, 0, 0); }

        public Load {
            if (stoves < 0 || coils < 0 || stoves + coils > MAX * 4 || prepaid < 0 || prepaid > MAX_CREDIT)
                throw new IllegalArgumentException("Invalid blast equipment");
        }

        public boolean alloy() { return (material & METAL) == STEEL; }
        public boolean rich() { return (material & CRUSHED) != 0 && !alloy(); }
        public boolean bulk() { return stoves > 0; }
        public boolean canAlloy() { return size() >= 4; }
        public int size() { return stoves + 1; }
        public int output() { return size() + (rich() ? size() / 4 : 0); }
        public int waterMb() { return WATER_MB * (alloy() ? size() : Math.ceilDiv(size(), 2)); }
        public boolean inductive() { return coils > 0 && !alloy(); }
        public int makeUpJ() {
            if (!inductive()) return 0;
            // Distributed windings reduce leakage. No fuel, no heat minted
            // beyond this charge: dismantling a ring cannot refund energy.
            return Math.max(0, heat() - prepaid) * (2000 - 40 * (coils - 1));
        }
        public int workJ() { return (!bulk() ? WORK_J : (alloy() ? 1800 : 600) * size()) + makeUpJ(); }
        public int ceilingW() { return column.gentle() ? 2000 : Math.min(8000, (3 + coils) * 1000); }
        public int ticks() {
            int air = blastTicks();
            if (air == 0 || makeUpJ() == 0) return air;
            return Math.max(air, 10 * Math.ceilDiv(workJ(), ceilingW() / 2));
        }
        private int blastTicks() {
            if (!bulk() || !column.ready()) return column.ticks();
            int stroke = column.gentle() ? 4 : 5 - column.courses();
            return 10 * stroke * (alloy() ? 3 : 1);
        }
        public int coolantPerMinute() { return ticks() == 0 ? 0 : 1_200 * waterMb() / ticks(); }
        public int pulseJ() { return ticks() == 0 ? 0 : Math.ceilDiv(workJ(), ticks() / 10); }
        public int watts() { return 2 * pulseJ(); }
        public int perMinute() { return ticks() == 0 ? 0 : 1200 * output() / ticks(); }

        /// Four hot shares return one share of heat to the next charge. Steel
        /// needs fresh carbon, so a previously paid ore charge stays in reserve.
        public int heat() { return size() - size() / 4; }
        public int coal(int credit) { return alloy() ? Math.ceilDiv(size(), 4) : coils == 0 && credit < heat() ? 1 : 0; }
        public int after(int credit) {
            if (alloy()) return credit;
            if (inductive()) return Math.max(0, credit - heat());
            return credit + coal(credit) * column.castsPerFuel() - heat();
        }
    }

    /// A crucible paired to one winding; used by the real furnace and its process sheet.
    public static Load inductionHeat(int material) { return new Load(new HotBlast(1, false), 3, material, 1, 0); }

    public static Load load(int code) { return new Load(read(code), Integer.bitCount(banks(code)), code, coils(code), credit(code)); }

    public static int credit(int code) { return Math.min(MAX_CREDIT, code >>> 3 & 15); }
    public static HotBlast read(int code) {
        return new HotBlast(Math.min(MAX + 1, code & 7), (code & GENTLE) != 0);
    }
}
