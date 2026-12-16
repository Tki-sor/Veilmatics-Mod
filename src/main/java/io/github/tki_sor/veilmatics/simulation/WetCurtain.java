package io.github.tki_sor.veilmatics.simulation;

/// Side-mounted evaporative trim for an existing condenser. Heat is already
/// settled to the present tick; the dry path is a target, never a credit.
public final class WetCurtain {
    public static final int PERIOD = Electrical.TICKS_PER_SECOND;
    public static final int J_PER_MB = 80;
    public static final int DOSE_MB = 50;
    public static final int POWER_W = DOSE_MB * J_PER_MB * Electrical.TICKS_PER_SECOND / PERIOD;
    public static final int BATCH_MB = Math.ceilDiv(CondensingJacket.HEAT_PER_BATCH_J, J_PER_MB);
    private WetCurtain() {}

    /// Committed heat rather than rated power, for a single horizontal
    /// tank seat. A tower has no container, client ticker or extra packets.
    public enum Status { UNBOUND, BLOCKED, CLOSED, DRY, READY, ACTIVE }
    public record Meter(int waterMb, int heatJ, Status status, boolean fullWindow) {
        public static final Meter EMPTY = new Meter(0, 0, Status.UNBOUND, false);
    }

    public static final int WINDOW_TICKS = 4 * Electrical.TICKS_PER_SECOND;

    /// At most one dose per second on a given outlet. Four receipts are
    /// sufficient for a true sliding 80-tick window even if shots are sparse.
    public static final class Ledger {
        private static final int SLOTS = WINDOW_TICKS / PERIOD;
        private final long[] paid = new long[SLOTS];
        private final int[] released = new int[SLOTS];
        private long since = -1;
        private int cursor;

        public void attach(long tick) {
            if (since < 0 || tick < since) since = tick;
        }

        /// A replacement tower starts a fresh register. The previous charge
        /// still occupies the outlet until the full hydraulic stroke ends.
        public void detach() {
            since = -1;
            for (int i = 0; i < SLOTS; i++) released[i] = 0;
        }

        public boolean ready(long now) {
            return now >= paid[(cursor + SLOTS - 1) % SLOTS];
        }

        public void post(long now, int mb, int heatJ) {
            if (!ready(now) || mb < 1 || mb > DOSE_MB || heatJ < 1 || heatJ > mb * J_PER_MB)
                throw new IllegalArgumentException("Invalid evaporative stroke");
            attach(now);
            paid[cursor] = now + PERIOD;
            released[cursor] = heatJ << 8 | mb;
            cursor = (cursor + 1) % SLOTS;
        }

        public Meter read(long now, Status status) {
            attach(now);
            int water = 0, thermal = 0;
            for (int i = 0; i < SLOTS; ++i) {
                long age = now - (paid[i] - PERIOD);
                if (age < 0 || age >= WINDOW_TICKS) continue;
                water += released[i] & 255;
                thermal += released[i] >>> 8;
            }
            return new Meter(water, thermal, status, now - since >= WINDOW_TICKS);
        }
    }

    /// A sealed loop costs 200 mB per boiler charge. With vents, keep the
    /// dry side busy for one rated boiler cycle before spending reserve water.
    public static int demand(CondensingJacket jacket, boolean flush) {
        int target = flush ? 0 : jacket.rejectionW() * Electrical.STEAM_BATCH_J / Electrical.STEAM_W;
        int excess = Math.max(0, jacket.heatJ() - target);
        return Math.min(DOSE_MB, Math.ceilDiv(excess, J_PER_MB));
    }

    public static int spare(int totalMb, int floorMb) {
        return Math.max(0, totalMb - Math.max(CondensingJacket.MIN_WATER_MB, floorMb));
    }

    public static int draw(CondensingJacket jacket, boolean flush, int totalMb, int floorMb) {
        return jacket.primed() ? Math.min(demand(jacket, flush), spare(totalMb, floorMb)) : 0;
    }

    public static int after(int heatJ, int chargedMb) {
        return Math.max(0, heatJ - Math.max(0, Math.min(chargedMb, DOSE_MB)) * J_PER_MB);
    }
}
