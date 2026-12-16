package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;

/// A drawing for one collector. Route outwards from the drain in successive
/// rings, then point each new lip to an earlier ring. On an open roof that
/// produces one straight main gutter; a chimney can divert its tributaries.
/// Existing panels may be reconnected, but are never turned or sold twice.
public final class RainLayout {
    private RainLayout() {}

    public static final int FIELD = ((1 << AREA) - 1) & ~HUB;
    public static final int INNER = inner();
    private static final int SMALL = 1 << AREA;
    private static final int EAST_WEST = SMALL << 1;
    private static final int[] DX = { 0, 1, 0, -1 };
    private static final int[] DZ = { -1, 0, 1, 0 };

    private static int inner() {
        int cells = 0;
        for (int i = 0; i < AREA; i++)
            if (Math.abs(x(i)) < REACH && Math.abs(z(i)) < REACH) cells |= 1 << i;
        return cells & FIELD;
    }

    /// Only these two switches and a set of omissions can be ordered. No
    /// orientation, supply rate or previous catch can be chosen by a client.
    public record Cut(int flags) {
        public boolean valid() { return (flags & ~(FIELD | SMALL | EAST_WEST)) == 0; }
        public int radius() { return (flags & SMALL) == 0 ? REACH : REACH - 1; }
        public boolean eastWest() { return (flags & EAST_WEST) != 0; }
        public int area() { return (flags & SMALL) == 0 ? FIELD : INNER; }
        public int skipped() { return area() & flags; }
        public Cut axis() { return new Cut(flags ^ EAST_WEST); }
        public Cut tap(int cell) {
            if (cell == CENTER) return new Cut(flags ^ SMALL);
            if (cell < 0 || cell >= AREA || (area() & 1 << cell) == 0) return this;
            return new Cut(flags ^ (1 << cell));
        }
    }

    /// Two bit planes encode the existing downhill directions, N/E/S/W.
    /// Occupied non-panel cells cannot be bought or replaced by this tool.
    public record Surface(int fitted, int low, int high, int occupied) {
        public Surface {
            fitted &= FIELD;
            low &= fitted;
            high &= fitted;
            occupied &= FIELD & ~fitted;
        }
        public int direction(int cell) { return ((low >>> cell) & 1) | ((high >>> cell) & 1) << 1; }
        public int connected() {
            var deck = new RainDeck();
            for (int i = 0; i < AREA; i++) if ((fitted & 1 << i) != 0) {
                int d = direction(i);
                deck.aim(i, DX[d], DZ[d]);
            }
            return deck.connected();
        }
    }

    public record Plan(Surface base, Cut cut, Surface result, int before, int after) {
        public int additions() { return result.fitted & ~base.fitted; }
        public int cost() { return Integer.bitCount(additions()); }
        public int isolated() { return cut.area() & ~(result.fitted | base.occupied | cut.skipped()); }
        public int gain() { return Integer.bitCount(after & ~before); }
    }

    private static boolean drains(int i, int side, int known) {
        int dest = index(x(i) + DX[side], z(i) + DZ[side]);
        return dest >= 0 && (known & 1 << dest) != 0;
    }

    private static int choose(int cell, boolean eastWest, int known) {
        int horizontal = x(cell) < 0 ? 1 : 3;
        int vertical = z(cell) < 0 ? 2 : 0;
        int a = eastWest ? vertical : horizontal;
        int b = eastWest ? horizontal : vertical;
        if (drains(cell, a, known)) return a;
        if (drains(cell, b, known)) return b;
        if (drains(cell, b ^ 2, known)) return b ^ 2;
        return drains(cell, a ^ 2, known) ? a ^ 2 : -1;
    }

    public static Plan route(Surface site, Cut cut) {
        if (!cut.valid()) throw new IllegalArgumentException("Invalid collector cut");
        int free = cut.area() & ~(site.fitted | site.occupied | cut.skipped());
        int known = HUB, low = site.low, high = site.high;
        while (true) {
            int ring = 0;
            for (int i = 0; i < AREA; i++) {
                int bit = 1 << i;
                if ((known & bit) != 0) continue;
                if ((site.fitted & bit) != 0) {
                    if (drains(i, site.direction(i), known)) ring |= bit;
                } else if ((free & bit) != 0) {
                    int d = choose(i, cut.eastWest(), known);
                    if (d < 0) continue;
                    low |= (d & 1) << i;
                    high |= (d >> 1) << i;
                    ring |= bit;
                }
            }
            if (ring == 0) break;
            known |= ring;
        }
        var result = new Surface(site.fitted | (known & free), low, high, site.occupied);
        return new Plan(site, cut, result, site.connected(), known);
    }
}
