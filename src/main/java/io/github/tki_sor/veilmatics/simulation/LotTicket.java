package io.github.tki_sor.veilmatics.simulation;

/// One ticket belongs to one conveyor. A sustained signal cannot buy a second
/// lot. The edge latch survives chunk unload; a manual stop must be released by
/// hand, even when the side rail bounces. Only a committed handoff advances it.
public record LotTicket(int goal, int shipped, boolean open, boolean paused, boolean high) {
    public static final int MAX = 999;
    public static final LotTicket PARKED = new LotTicket(16, 0, false, false, false);

    public LotTicket {
        if (goal < 1 || goal > MAX || shipped < 0 || shipped > goal || open && paused
                || shipped == goal && (open || paused) || shipped > 0 && shipped < goal && !open && !paused)
            throw new IllegalArgumentException("Inconsistent lot ticket");
    }

    public boolean complete() { return shipped == goal; }
    public int left() { return goal - shipped; }
    public int signal() { return 15 * shipped / goal; }
    public int display() { return complete() ? goal : left(); }

    public LotTicket lever() {
        return new LotTicket(goal, complete() ? 0 : shipped, !open, open, high);
    }

    public LotTicket rail(boolean powered) {
        if (high == powered) return this;
        boolean start = powered && !open && !paused;
        return new LotTicket(goal, start ? 0 : shipped, open || start, paused, powered);
    }

    public LotTicket delivered() {
        if (!open) return this;
        return new LotTicket(goal, shipped + 1, shipped + 1 < goal, false, high);
    }

    public LotTicket preset(int count) {
        if (open) return this;
        return new LotTicket(Math.clamp(count, 1, MAX), 0, false, false, high);
    }

    /// Three independent wheels; skip 000. No hidden carry across adjacent
    /// wheels, so the first two digits stay set as the operator adjusts units.
    public LotTicket wheel(int place) {
        if (open || place != 1 && place != 10 && place != 100) return this;
        int n = goal + (goal / place % 10 == 9 ? -9 : 1) * place;
        return preset(n == 0 ? place : n);
    }

    public int packed() {
        return goal | shipped << 10 | (open ? 1 << 20 : 0) | (paused ? 1 << 21 : 0) | (high ? 1 << 22 : 0);
    }

    public static LotTicket restore(int bits) {
        if (bits == 0) return PARKED;
        int goal = bits & 1023;
        int shipped = bits >>> 10 & 1023;
        boolean high = (bits & (1 << 22)) != 0;
        try {
            if (bits >>> 23 == 0)
                return new LotTicket(goal, shipped, (bits & (1 << 20)) != 0, (bits & (1 << 21)) != 0, high);
        } catch (IllegalArgumentException malformed) {
            // Never silently substitute a live order for a damaged one.
        }
        return new LotTicket(PARKED.goal, 0, false, true, high);
    }
}
