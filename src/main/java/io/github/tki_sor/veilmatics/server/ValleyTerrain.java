package io.github.tki_sor.veilmatics.server;

/// Survey for the standalone creative valley. The river and both benches
/// belong to terrain generation, so new chunks meet the plant on all edges.
/// There is no tick-time terrain scan, excavation, or "repair" on reload.
public final class ValleyTerrain {
    public static final int DATUM = 72;
    public static final int RIVER_LEVEL = 62;
    public static final int QUAY = -31, HEAD = -1, ROPE = -6, RISE = 8;
    public static final int WALK = 4;
    public static final int LOWER = DATUM - RISE;
    public static final long SEED = 0x46595244L;

    private ValleyTerrain() {}

    public static boolean upper(int x, int z) {
        // Extra verge behind the east receiving crate. Leave room to stand
        // and restock it, not a loader hanging out over the old cut.
        if (x > 34 && x <= 36 && z >= 0 && z <= 4) return true;
        if (z >= 12 && z <= 34) return x >= -5 && x <= 34;
        if (z < -17 || z > 11 || x > 34) return false;
        // Recess in the retaining wall for the rising, loaded hanger.
        return x >= (Math.abs(z - ROPE) <= 1 ? HEAD : -6);
    }

    public static boolean lower(int x, int z) {
        return x >= -43 && x <= QUAY && z >= -12 && z <= 6;
    }

    public static int walkway(int x) {
        return LOWER + Math.clamp(Math.floorDiv(x - QUAY + 1, 3), 0, RISE);
    }

    static boolean clearSite(int x, int z) {
        return x >= -8 && x <= 37 && z >= -20 && z <= 37
                || x >= -46 && x <= -5 && z >= -9 && z <= 7
                || x >= -45 && x <= -28 && z >= -15 && z <= -8;
    }

    private static double ramp(double n) {
        double x = Math.clamp(n, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static double ridge(double along, double out) {
        double rib = Math.sin(along * .092) + .46 * Math.sin(along * .183 + 1.7);
        double distance = out + 3 * rib;
        return ramp(distance / 27.0) * (28 + 8 * rib) * (1 - ramp((distance - 36) / 54));
    }

    public static int surface(int x, int z) {
        if (upper(x, z)) return DATUM;
        if (lower(x, z)) return LOWER;
        int edge = Math.max(Math.abs(x), Math.abs(z));
        if (edge >= 112) return IndustrialTerrain.drySurface(SEED, x, z);

        double bend = -19 + 3.2 * Math.sin((z + 6) * .067) + 1.1 * Math.sin((z + 6) * .152);
        double cross = x - bend, bank = Math.abs(cross);
        double small = IndustrialTerrain.noise(SEED + 51, x, z, 5);
        double broad = IndustrialTerrain.noise(SEED + 71, x, z, 17);
        double swell = ridge(x, -z - 17) + ridge(z, x - 36) + ridge(-z, -x - 44)
                + .75 * ridge(x + 18, z - 38);
        double cliff = Math.min(43, swell);
        double gravel = 58 + small + 1.8 * broad + Math.min(3, bank * .45);
        double apron = (cross < 0 ? LOWER : DATUM) + 1.4 * broad + .9 * small;
        double hill = apron + cliff + (4.5 * broad + 2 * small) * ramp(cliff / 10);
        // Sharp outcrops flank the water; the inner bank stays shallow.
        double h = gravel + (hill - gravel) * ramp((bank - 3 + small) / (cross < 0 ? 8 : 11));
        if (edge > 75) h += (IndustrialTerrain.drySurface(SEED, x, z) - h) * ramp((edge - 75) / 37.0);
        int top = (int) Math.round(h);
        if (x > QUAY && x < -6 && Math.abs(z - WALK) <= 1) {
            top = Math.min(top, walkway(x) - 2);
        }
        if (x > QUAY && x < HEAD && Math.abs(z - ROPE) <= 1) {
            // Keep real clearance below the low side of a full basket,
            // including approach angle and lateral sway. No visual-only cut.
            int limit = LOWER - 2 + (x - QUAY) * RISE / (HEAD - QUAY);
            top = Math.min(top, limit);
        }
        return top;
    }
}
