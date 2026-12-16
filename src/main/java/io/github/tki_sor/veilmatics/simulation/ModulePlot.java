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
