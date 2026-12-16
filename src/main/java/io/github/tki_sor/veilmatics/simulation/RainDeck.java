package io.github.tki_sor.veilmatics.simulation;

/// An apron is a directed five-by-five roof, not a sum of nearby blocks.
/// Bits point down the actual gutters. Separate drains can own adjacent
/// patches, but no patch can earn rain for two drains at once.
public final class RainDeck {
    public static final int REACH = 2;
    public static final int SIDE = REACH * 2 + 1;
    public static final int AREA = SIDE * SIDE;
    public static final int CENTER = AREA / 2;
    public static final int HUB = 1 << CENTER;
    public static final int PERIOD = Electrical.TICKS_PER_SECOND;
    public static final int RAIN_MB = ProcessWater.BUCKET_MB / (2 * AREA);
    public static final int STORM_MB = RAIN_MB * 2;
    private final int[] downhill = new int[AREA];

    public static int index(int x, int z) {
        return x < -REACH || x > REACH || z < -REACH || z > REACH ? -1
                : (z + REACH) * SIDE + x + REACH;
    }

    public static int x(int cell) { return cell % SIDE - REACH; }
    public static int z(int cell) { return cell / SIDE - REACH; }

    public void aim(int cell, int dx, int dz) {
        if (cell < 0 || cell >= AREA || cell == CENTER) return;
        int dest = index(x(cell) + dx, z(cell) + dz);
        downhill[cell] = dest >= 0 && Math.abs(dx) + Math.abs(dz) == 1 ? 1 << dest : 0;
    }

    /// Single hop of the same directed route used for collection.
    int downstream(int cell) {
        return downhill[cell] == 0 ? -1 : Integer.numberOfTrailingZeros(downhill[cell]);
    }

    /// Seed from the one drain. Cycles and broken links never join the set.
    public int connected() {
        int seen = HUB, last;
        do {
            last = seen;
            for (int i = 0; i < AREA; i++) if ((downhill[i] & seen) != 0) seen |= 1 << i;
        } while (seen != last);
        return seen;
    }

    /// Local incoming limbs for a tile looking downhill. Carry-only tiles
    /// count as wet; a nearby wing pointing away does not grow a connection.
    public int inlets(int cell, int pouring) {
        int into = downhill[cell];
        if (into == 0 || (pouring & 1 << cell) == 0) return 0;
        int next = Integer.numberOfTrailingZeros(into);
        int dx = x(next) - x(cell), dz = z(next) - z(cell);
        int incoming = feeds(cell, dz, -dx, pouring) ? 1 : 0;
        if (feeds(cell, -dz, dx, pouring)) incoming |= 2;
        if (feeds(cell, -dx, -dz, pouring)) incoming |= 4;
        return incoming;
    }

    private boolean feeds(int cell, int dx, int dz, int wet) {
        int i = index(x(cell) + dx, z(cell) + dz);
        return i >= 0 && (wet & 1 << i) != 0 && downhill[i] == 1 << cell;
    }

    public static int drops(boolean thunder) { return thunder ? STORM_MB : RAIN_MB; }

    /// Zero is dry. The last comparator detent requires the full storm rate.
    public static int strength(int received) {
        return received <= 0 ? 0 : 1 + 14 * Math.min(received, AREA * STORM_MB) / (AREA * STORM_MB);
    }

    public record Run(int washed, int pouring, int amount) {}

    /// A covered gutter can still carry water from a neighbour. Truncate the
    /// very last mB to the space we really received, not the predicted yield.
    public Run runoff(int raining, boolean thunder, int accepted) {
        int available = raining & connected();
        int take = Math.clamp(accepted, 0, Integer.bitCount(available) * drops(thunder));
        int washed = 0, pouring = 0, left = take;
        for (int i = 0; i < AREA && left > 0; ++i) {
            int bit = 1 << ((CENTER + i) % AREA);
            if ((available & bit) == 0) continue;
            washed |= bit;
            left -= drops(thunder);
            while (bit != 0 && (pouring & bit) == 0) {
                pouring |= bit;
                bit = downhill[Integer.numberOfTrailingZeros(bit)];
            }
        }
        return new Run(washed, pouring, take);
    }
}
