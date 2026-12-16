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
