package io.github.tki_sor.veilmatics.simulation;

/// The Y selector is always read from the bottom up, even for a survey
/// dragged from the roof down to the floor. The sheet is north-up in plan:
/// x grows right, z grows down. Keys never change when the preview rotates.
public record ModulePlot(ModuleSpan span, int turns) {
    public ModulePlot {
        turns &= 3;
    }

    public int width() { return (turns & 1) == 0 ? span.width() : span.depth(); }
    public int depth() { return (turns & 1) == 0 ? span.depth() : span.width(); }
    public int floors() { return span.height(); }
    public int y(int floor) { return Math.min(0, span.y()) + floor; }
    public int floor(int key) { return span.dy(key) - Math.min(0, span.y()); }

    private int east(int key) { return span.dx(key) - Math.min(0, span.x()); }
    private int south(int key) { return span.dz(key) - Math.min(0, span.z()); }

    public int column(int key) {
        return switch (turns) {
            case 0 -> east(key);
            case 1 -> span.depth() - 1 - south(key);
            case 2 -> span.width() - 1 - east(key);
            default -> south(key);
        };
    }

    public int row(int key) {
        return switch (turns) {
            case 0 -> south(key);
            case 1 -> east(key);
            case 2 -> span.depth() - 1 - south(key);
            default -> span.width() - 1 - east(key);
        };
    }

    /// Inverse hit testing returns no address in margins or inter-floor
    /// space. Key zero is an ordinary, selectable cell, never a sentinel.
    public int key(int column, int floor, int row) {
        if (column < 0 || column >= width() || floor < 0 || floor >= floors() || row < 0 || row >= depth())
            return -1;
        int x = (turns & 1) == 0 ? column : row;
        int z = (turns & 1) == 0 ? row : column;
        if (turns >= 2) x = span.width() - 1 - x;
        if (turns == 1 || turns == 2) z = span.depth() - 1 - z;
        return span.pack(x + Math.min(0,span.x()),y(floor),z + Math.min(0,span.z()));
    }

    /// A pin can refer to an actual machine rather than the picked
    /// corner. The server still signs and bills the same original
    /// corner; this offset is purely a construction aid on the client.
    public record Offset(int x, int y, int z) {}

    public Offset pivot(int key) {
        if (key == -1) return new Offset(0,0,0);
        if (!span.valid(key)) throw new IllegalArgumentException("Invalid pivot");
        var rotated = span.turn(turns);
        return new Offset(column(key)+Math.min(0,rotated.x()),span.dy(key),row(key)+Math.min(0,rotated.z()));
    }

    /// Advance the near edge of the next module past the far edge of
    /// the previous module. The two may have different rotations. Keep
    /// the chosen socket in line across the perpendicular axis.
    public Offset step(int oldTurns, int key, int east, int south, int gap) {
        if ((east != 0 ? south != 0 || east != 1 && east != -1 : south != 1 && south != -1)
                || gap < 0 || gap > 32) throw new IllegalArgumentException("Invalid module stride");
        var previous = new ModulePlot(span,oldTurns);
        var old = previous.pivot(key);
        var next = pivot(key);
        var a = span.turn(previous.turns);
        var b = span.turn(turns);
        return new Offset(east == 0 ? old.x-next.x : stride(a.x(),b.x(),east,gap), 0,
                south == 0 ? old.z-next.z : stride(a.z(),b.z(),south,gap));
    }

    private static int stride(int previous, int next, int sign, int gap) {
        return sign * (1 + gap + Math.max(0, previous * sign) + Math.max(0, -next * sign));
    }

    /// 5 bits each for column and row, 4 for floor. Unlike a cell key
    /// this is relative to the bottom northwest corner of the turned
    /// picture. It works on a card with no signed extents or site data.
    public static final int ADDRESSES = ModuleSpan.SIDE * ModuleSpan.SIDE * ModuleSpan.HEIGHT;

    public int address(int key) {
        if (!span.valid(key)) throw new IllegalArgumentException("Missing cell");
        return column(key) | row(key) << 5 | floor(key) << 10;
    }

    public static int eastOf(int address) { return address & 31; }
    public static int southOf(int address) { return address >>> 5 & 31; }
    public static int floorOf(int address) { return address >>> 10; }

    public int resolve(int address) {
        if (address < 0 || address >= ADDRESSES) return -1;
        return key(eastOf(address),floorOf(address),southOf(address));
    }

    /// Only the two Y planes can be revised. Keep the original XZ pivot
    /// and direction, including a downward selection through empty space.
    public record Cut(int start, int end) {}
    public Cut cut(int bottom, int top) {
        if (bottom < 0 || bottom > top || top >= floors()) throw new IllegalArgumentException("Invalid floor range");
        return span.y() < 0 ? new Cut(y(top), y(bottom)) : new Cut(y(bottom), y(top));
    }

    /// Signed offsets from the existing pin. A valid crop must lose at
    /// least one plane. The server still takes a fresh on-site survey.
    public boolean narrower(int start, int end) {
        if (start == 0 && end == span.y()) return false;
        return span.y() < 0 ? start <= 0 && end >= span.y() && end <= start
                : start >= 0 && end <= span.y() && end >= start;
    }
}
