package io.github.tki_sor.veilmatics.simulation;

/// Three separately fed, standard-speed etching cells. Cutoffs and restores
/// fall on whole working strokes. Each completed batch consumes one dose
/// and produces one copper by-product. The allowance is the total available
/// space across the outlet and storage, never the nominal size of a chest.
public record GalleryTrial(int doses, int room, boolean unpowered, boolean clear) {
    public static final int WATER = 0, TAIL = 1, POWER = 2;
    public static final int PERIOD = Electrical.WORKSHOP_TICKS, TICKS = PERIOD * 11;
    public static final int WEST = 5, NEAR = 3, FAR = 7;
    public static final int MAX_DOSES = ProcessWater.BUCKET_MB / ProcessWater.ELECTROLYSIS_MB;
    public static final int MAX_ROOM = 3;

    public GalleryTrial {
        doses = Math.clamp(doses, 1, MAX_DOSES);
        room = Math.clamp(room, 0, MAX_ROOM);
    }

    public int tick(double phase) { return Math.clamp((int) (phase * TICKS), 0, TICKS); }
    public static int bay(int cell) { return cell == WATER ? WEST : cell == TAIL ? NEAR : FAR; }
    private int allowance(int cell) { return cell == WATER ? doses : cell == TAIL ? room : 0; }

    public int cut(int cell) {
        return clear || cell == POWER && !unpowered ? TICKS : (2 + cell) * PERIOD;
    }

    public int trip(int cell) { return Math.min(TICKS, cut(cell) + allowance(cell) * PERIOD); }
    public int reset(int cell) { return cut(cell) == TICKS ? TICKS : (7 + cell) * PERIOD; }
    public boolean isolated(int cell, int tick) { return tick >= cut(cell) && tick < reset(cell); }
    public boolean stopped(int cell, int tick) { return tick >= trip(cell) && tick < reset(cell); }

    public int reserve(int cell, int tick) {
        if (!isolated(cell, tick)) return allowance(cell);
        return Math.max(0, allowance(cell) - (tick - cut(cell)) / PERIOD);
    }

    public int produced(int cell, int tick) {
        int lost = Math.clamp(tick - trip(cell), 0, reset(cell) - trip(cell));
        return (tick - lost) / PERIOD;
    }

    public int next(int tick) {
        int after = TICKS;
        for (int cell = WATER; cell <= POWER; cell++) {
            if (cut(cell) > tick) after = Math.min(after, cut(cell));
            if (trip(cell) > tick) after = Math.min(after, trip(cell));
            if (reset(cell) > tick) after = Math.min(after, reset(cell));
        }
        return after == TICKS ? 0 : after;
    }
}
