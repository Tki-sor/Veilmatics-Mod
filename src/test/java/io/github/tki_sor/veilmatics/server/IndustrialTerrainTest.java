package io.github.tki_sor.veilmatics.server;

import java.util.HashSet;

public final class IndustrialTerrainTest {
    public static void main(String[] args) {
        var starts = new HashSet<IndustrialTerrain.Start>();
        var profiles = new HashSet<Long>();
        int river = 0, forest = 0, plains = 0, min = 999, max = 0, step = 0;
        for (int i = 0; i < 192; i++) {
            long seed = i * 0x9e3779b97f4a7c15L;
            var p = IndustrialTerrain.locate(seed);
            starts.add(p);
            if (p.y() < 67 || p.y() != IndustrialTerrain.surface(seed, p.x(), p.z()) + 1)
                throw new AssertionError("Unsafe spawn " + p);
            long profile = 0;
            for (int x = -512; x <= 512; x += 16) {
                for (int z = -512; z <= 512; z += 16) {
                    int y = IndustrialTerrain.surface(seed, x, z);
                    int west = IndustrialTerrain.surface(seed, x - 1, z);
                    int north = IndustrialTerrain.surface(seed, x, z - 1);
                    step = Math.max(step, Math.max(Math.abs(y - west), Math.abs(y - north)));
                    if (y <= 63) river++;
                    else if (IndustrialTerrain.forest(seed, x, z)) forest++;
                    else plains++;
                    min = Math.min(min, y);
                    max = Math.max(max, y);
                    profile = 31 * profile + y;
                    if (y != IndustrialTerrain.surface(seed, x, z)) throw new AssertionError("Order dependence");
                }
            }
            profiles.add(profile);
            if (!p.equals(IndustrialTerrain.locate(seed))) throw new AssertionError("Spawn moved");
        }
        System.out.printf("starts=%d profiles=%d heights=%d..%d step=%d river=%d forest=%d plains=%d%n",
                starts.size(), profiles.size(), min, max, step, river, forest, plains);
        if (profiles.size() != 192 || starts.size() < 175 || min > 60 || max < 105 || step > 8
                || river < 30000 || forest < 100000 || plains < 100000) throw new AssertionError("Terrain distribution");
    }
}
