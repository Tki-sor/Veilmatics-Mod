package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ValleyTerrain.*;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;

/// This is the same ground profile used by the dedicated world codec.
public final class ValleyTerrainTest {
    public static void main(String[] args) {
        int low = 500, high = -500, pads = 0, water = 0, clearance = 64;
        for (int z = -115; z <= 115; z++) {
            for (int x = -115; x <= 115; x++) {
                int y = surface(x, z);
                if (y != surface(x, z)) throw new AssertionError("Non-repeatable site");
                if (Math.max(Math.abs(x), Math.abs(z)) >= 112 && y != IndustrialTerrain.surface(SEED, x, z))
                    throw new AssertionError("Exterior seam");
                if (upper(x, z)) {
                    if (y != DATUM) throw new AssertionError("Uneven upper bay");
                    pads++;
                }
                if (lower(x, z) && y != LOWER) throw new AssertionError("Uneven loading dock");
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
        }
        if (low >= RIVER_LEVEL || high < 101 || pads < 1750) throw new AssertionError("Missing terrain features");
        var span = new RopeSpan(HEAD - QUAY, RISE);
        for (int i = 1; i < span.run(); i++) {
            int x = QUAY + i;
            if (surface(x, ROPE) < RIVER_LEVEL) water++;
            for (int dz = -1; dz <= 1; dz++) {
                int obstruction = Math.max(surface(x, ROPE + dz), RIVER_LEVEL);
                clearance = Math.min(clearance, LOWER + 2 + span.floor(i) - obstruction - 1);
                if (!clearSite(x, ROPE + dz)) throw new AssertionError("Trees intrude on carrying rope");
                if (x < -6 && surface(x, WALK + dz) >= walkway(x)) throw new AssertionError("Maintenance crossing buried");
            }
            if (Math.abs(walkway(x) - walkway(x - 1)) > 1) throw new AssertionError("Maintenance crossing too steep");
        }
        if (water < 6 || clearance < 1) throw new AssertionError("Water=" + water + " clear=" + clearance);
        for (int z : new int[] {ROPE, ROPE + 8})
            for (int dz = -3; dz <= 3; dz++)
                for (int x = HEAD; x <= 17; x++)
                    if (!upper(x, z + dz)) throw new AssertionError("First or expansion line intrudes into ravine");
        System.out.printf("Valley %d..%d, %d floor tiles, water %d, loaded-carrier clearance %d%n", low, high, pads, water, clearance);
    }
}
