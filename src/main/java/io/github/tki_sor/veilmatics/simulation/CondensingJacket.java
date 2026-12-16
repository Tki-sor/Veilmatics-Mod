package io.github.tki_sor.veilmatics.simulation;

/// 水量决定瞬时热容量。敞开的罐壁和贯通翅片的穿堂风负责排热。
public record CondensingJacket(int waterMb, int heatJ, int openFaces, int ducts) {
    public static final int BANK_SIZE = 4;
    public static final int REARM_TICKS = 6;
    public static final int MAX_FINS = 4;
    public static final int DUCT_W = 500;
    public CondensingJacket(int waterMb, int heatJ, int openFaces) { this(waterMb, heatJ, openFaces, 0); }

    public static final int HEAT_PER_BATCH_J = Electrical.STEAM_BATCH_J / 2;
    public static final int MIN_WATER_MB = ProcessWater.BUCKET_MB;
    public static final int FACE_W = 1_000;
    public static final int FULL_LOAD_FACES = Math.ceilDiv(Electrical.STEAM_W * HEAT_PER_BATCH_J,
            Electrical.STEAM_BATCH_J * FACE_W);
    public static final int MAX_HEAT_J = HEAT_PER_BATCH_J * ProcessWater.RESERVE_MB / MIN_WATER_MB;

    public boolean primed() { return waterMb >= MIN_WATER_MB; }
    public int capacityJ() { return waterMb * HEAT_PER_BATCH_J / MIN_WATER_MB; }
    public int rejectionW() { return openFaces * FACE_W + ducts * DUCT_W; }
    public int batchesReady() { return Math.max(0, capacityJ() - heatJ) / HEAT_PER_BATCH_J; }
    public boolean canAccept() { return batchesReady() > 0; }
    public int continuousW() {
        return primed() ? Math.min(Electrical.STEAM_W, rejectionW() * Electrical.STEAM_BATCH_J / HEAT_PER_BATCH_J) : 0;
    }
    private int joulesPerTick() { return rejectionW() / Electrical.TICKS_PER_SECOND; }
    public int waitTicks() {
        if (canAccept()) return 0;
        if (!primed() || rejectionW() == 0) return -1;
        return Math.ceilDiv(heatJ + HEAT_PER_BATCH_J - capacityJ(), joulesPerTick());
    }
    public int afterTicks(long ticks) {
        if (rejectionW() == 0 || ticks <= 0) return heatJ;
        int step = joulesPerTick();
        return ticks >= Math.ceilDiv(heatJ, step) ? 0 : heatJ - step * (int) ticks;
    }
}
