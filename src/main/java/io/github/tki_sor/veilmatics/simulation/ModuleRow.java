package io.github.tki_sor.veilmatics.simulation;

/// A run of complete bays. Empty aisles keep the sealed ends of adjacent
/// blueprints from silently joining. The quoted corner always grows in the
/// original survey's direction so every cell fits the signed diagram.
public record ModuleRow(int count, int gap, boolean alongX) {
    public static final ModuleRow SINGLE = new ModuleRow(1, 0, false);

    public static int limit(ModuleSpan unit, int cells, int gap, boolean alongX) {
        return limit(unit,cells,gap,alongX,false);
    }

    /// Only a bundle of compatible through-lines may share an end face.
    /// The server checks the actual transverse fittings before quoting.
    public static int limit(ModuleSpan unit, int cells, int gap, boolean alongX, boolean spool) {
        if (gap < (spool ? 0 : 1) || gap > ModuleSpan.SIDE || cells < 1) return 1;
        int face = (alongX ? unit.depth() : unit.width()) * unit.height();
        int reach = Math.min(ModuleSpan.SIDE, ModuleSpan.VOLUME / face);
        int stride = (alongX ? unit.width() : unit.depth()) + gap;
        return Math.min(ModuleSpan.CELLS / cells, (reach + gap) / stride);
    }

    public boolean fits(ModuleSpan unit, int cells) {
        return equals(SINGLE) || count > 1 && count <= limit(unit, cells, gap, alongX);
    }

    public int stepX(ModuleSpan unit) {
        return alongX ? (unit.x() < 0 ? -1 : 1) * (unit.width() + gap) : 0;
    }

    public int stepZ(ModuleSpan unit) {
        return alongX || count == 1 ? 0 : (unit.z() < 0 ? -1 : 1) * (unit.depth() + gap);
    }

    public ModuleSpan span(ModuleSpan unit) {
        return new ModuleSpan(unit.x() + (count - 1) * stepX(unit), unit.y(), unit.z() + (count - 1) * stepZ(unit));
    }
}
