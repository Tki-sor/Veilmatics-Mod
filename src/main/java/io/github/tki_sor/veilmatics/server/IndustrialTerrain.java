package io.github.tki_sor.veilmatics.server;

/** Stateless terrain sampling in absolute block coordinates, including negative chunks. */
final class IndustrialTerrain {
    private IndustrialTerrain() {}

    private static long hash(long seed, int x, int z) {
        long a = seed + x * 0x9e3779b97f4a7c15L + z * 0xd1b54a32d192ed03L;
        a = (a ^ (a >>> 30)) * 0xbf58476d1ce4e5b9L;
        a = (a ^ (a >>> 27)) * 0x94d049bb133111ebL;
        return a ^ (a >>> 31);
    }

    private static double value(long seed, int x, int z) {
        return (hash(seed, x, z) >>> 11) * 0x1.0p-52 - 1;
    }

    private static double smooth(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }

    private static double noise(long seed, double x, double z, double size) {
        double u = x / size, v = z / size;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double dx = smooth(u - i);
        return mix(mix(value(seed, i, j), value(seed, i + 1, j), dx),
                mix(value(seed, i, j + 1), value(seed, i + 1, j + 1), dx), smooth(v - j));
    }

    static int surface(long seed, int x, int z) {
        double u = x + 39 * noise(seed + 11, x, z, 115);
        double v = z + 39 * noise(seed + 12, x, z, 115);
        double river = Math.abs(noise(seed + 13, u, v, 183) + .12 * noise(seed + 14, v, u, 67));
        double slope = noise(seed + 15, u, v, 137);
        double ridge = smooth((slope - .13) * 1.4);
        double detail = noise(seed + 16, x, z, 46);
        double grass = 72 + 8 * slope + 3.6 * detail + noise(seed + 17, x, z, 17);
        double peaks = ridge * (34 + 16 * detail + 5 * noise(seed + 18, u, v, 21));
        double bed = 57 + 3 * detail;
        double land = mix(bed, grass, smooth((river - .018) * 5)) + peaks * smooth((river - .14) * 2.6);
        return (int) Math.round(land);
    }

    static boolean forest(long seed, int x, int z) {
        return noise(seed + 19, x, z, 82) + .28 * noise(seed + 20, x, z, 24) > .13;
    }

    record Start(int x, int y, int z) {}

    // Search natural shelves rather than levelling a disc around each player.
    static Start locate(long seed) {
        Start best = null;
        int score = Integer.MAX_VALUE;
        for (int i = 0; i < 96; i++) {
            long bits = hash(seed, i, 73);
            int x = ((int) (bits & 63) - 32) * 16 + 8;
            int z = ((int) ((bits >>> 8) & 63) - 32) * 16 + 8;
            int y = surface(seed, x, z);
            if (i > 0 && (y < 66 || y > 89)) continue;
            int worst = 0;
            for (int dx = -9; dx <= 9; dx += 9) {
                for (int dz = -9; dz <= 9; dz += 9) {
                    worst = Math.max(worst, Math.abs(y - surface(seed, x + dx, z + dz)));
                }
            }
            // The camp footprint should not require cutting into a sunlit slope.
            int excavation = 0;
            for (int dx = -5; dx <= 5 && excavation == 0; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    if (surface(seed, x + dx, z + dz) > y) {
                        excavation = 16;
                        break;
                    }
                }
            }
            int cost = excavation + worst * 3 + (forest(seed, x, z) ? 8 : 0) + (y < 66 || y > 89 ? 100 : 0);
            if (cost < score) {
                best = new Start(x, Math.max(y, 62) + 1, z);
                score = cost;
                if (cost == 0) break;
            }
        }
        return best;
    }
}
