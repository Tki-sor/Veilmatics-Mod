package io.github.tki_sor.veilmatics.simulation;

/// A reserve mark applies only to automatic draw. A bucket at the tank remains a manual override.
public record ReserveValve(int floorBuckets) {
    public static final int STEPS = ProcessWater.RESERVE_MB / ProcessWater.BUCKET_MB;
    public static final ReserveValve OPEN = new ReserveValve(0);

    public ReserveValve {
        floorBuckets = Math.clamp(floorBuckets, 0, STEPS);
    }
    public int floorMb() { return floorBuckets * ProcessWater.BUCKET_MB; }
    public int available(int stored) { return Math.max(0, stored - floorMb()); }
    public int usableMb() { return available(ProcessWater.RESERVE_MB); }
}
