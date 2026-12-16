package io.github.tki_sor.veilmatics.simulation;

/// Inclusive survey around a picked corner. The pin stays under the pointer when a
/// layout is turned; its old minimum corner is not silently used as a new pivot.
/// Fits in the movement protocol's short without truncating negative offsets.
public record ModuleSpan(int x, int y, int z) {
    public static final int SIDE = 32, HEIGHT = 16, VOLUME = 4096, CELLS = 384;

    public ModuleSpan {
        if (!allowed(x, y, z)) throw new IllegalArgumentException("Outside the survey frame");
    }

    public static boolean allowed(long dx, long dy, long dz) {
        return -SIDE < dx && dx < SIDE && -HEIGHT < dy && dy < HEIGHT && -SIDE < dz && dz < SIDE
                && (1 + Math.abs(dx)) * (1 + Math.abs(dy)) * (1 + Math.abs(dz)) <= VOLUME;
    }

    public int width() { return Math.abs(x) + 1; }
    public int height() { return Math.abs(y) + 1; }
    public int depth() { return Math.abs(z) + 1; }

    public ModuleSpan turn(int quarterTurns) {
        return switch (quarterTurns & 3) {
            case 1 -> new ModuleSpan(-z, y, x);
            case 2 -> new ModuleSpan(-x, y, -z);
            case 3 -> new ModuleSpan(z, y, -x);
            default -> this;
        };
    }

    public boolean contains(int dx, int dy, int dz) {
        return between(dx, x) && between(dy, y) && between(dz, z);
    }

    private static boolean between(int a, int edge) {
        return edge < 0 ? a >= edge && a <= 0 : a >= 0 && a <= edge;
    }

    /// The sign of the second corner also gives each offset's sign, so
    /// a signed delta is not needed for every block in a client preview.
    public int pack(int dx, int dy, int dz) {
        if (!contains(dx, dy, dz)) throw new IllegalArgumentException("Outside the survey frame");
        return Math.abs(dx) | Math.abs(dz) << 5 | Math.abs(dy) << 10;
    }

    public int dx(int key) { return Integer.signum(x) * (key & 31); }
    public int dy(int key) { return Integer.signum(y) * (key >>> 10 & 15); }
    public int dz(int key) { return Integer.signum(z) * (key >>> 5 & 31); }
    public boolean valid(int key) {
        return key >>> 14 == 0 && (key & 31) < width() && (key >>> 5 & 31) < depth() && (key >>> 10) < height();
    }
}
