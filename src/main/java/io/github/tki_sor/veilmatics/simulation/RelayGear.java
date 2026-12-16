package io.github.tki_sor.veilmatics.simulation;

/// The relay moves already lifted water. A packet is limited by stock, demand,
/// the selected gear and paid work. One spare joule is kept, never rounded up.
public enum RelayGear {
    TRIM(125), LINE(250), BOOST(500);

    public static final int J_PER_MB = 2;
    public static final int TURN_J = J_PER_MB * ProcessWater.BUCKET_MB;
    public static final int TICKS = PowerWindow.TICKS;
    private static final RelayGear[] GEARS = values();
    public final int packetMb;
    public final int rateMb;
    public final int powerW;

    RelayGear(int packetMb) {
        this.packetMb = packetMb;
        rateMb = packetMb * 20 / TICKS;
        powerW = rateMb * J_PER_MB;
    }

    public static RelayGear at(int index) {
        return index < 0 || index >= GEARS.length ? LINE : GEARS[index];
    }

    public RelayGear next() { return GEARS[(ordinal() + 1) % GEARS.length]; }

    public int demandMb(int freeMb, int availableMb) {
        return Math.clamp(Math.min(freeMb, availableMb), 0, packetMb);
    }

    public int shortfallJ(int demandMb, int heldJ) {
        return Math.max(0, Math.clamp(demandMb,0,packetMb)*J_PER_MB - Math.max(0,heldJ));
    }

    public int paidMb(int demandMb, int heldJ) {
        return demandMb(demandMb, heldJ / J_PER_MB);
    }
}
