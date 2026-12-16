package io.github.tki_sor.veilmatics.simulation;

/// A twelve-piece order from a crate. One belt carries a piece under the
/// diverter, a second takes it away. The instant the second belt accepts is
/// the instant that the real arm advances; an item still on that belt is
/// not yet in its destination crate. No unreachable machine is simulated.
public final class SpurTrial {
    public static final int LOT = 12;
    public static final int FRONT_CLOSED = 1, SIDE_CLOSED = 2, BYPASS = 4, UNPLUGGED = 8;
    public static final SpurTrial TWIN = new SpurTrial(SpurRatchet.PAIRS, 0, 0);

    public enum Lane { FRONT, SIDE, WAIT }

    /// State just before an attempt. On bypass the item can still travel,
    /// but it neither tests the side nor changes the tooth.
    public record Turn(int flags, int tooth, int front, int side, boolean preferSide, Lane lane) {
        public boolean has(int flag) { return (flags & flag) != 0; }
        public boolean inactive() { return has(BYPASS | UNPLUGGED); }
        public boolean overflow() {
            return lane != Lane.WAIT && !inactive() && preferSide != (lane == Lane.SIDE);
        }
        public int accepted() { return front + side; }
    }

    /// A scrubber position within the same immutable order. A change made
    /// on a past tooth only replans the unaccepted suffix of the order.
    public record Reading(int source, int front, int side, Turn next, double elapsed, boolean waiting,
                          boolean finished, boolean approaching, Lane moving, double progress) {
        public int routed() { return next.accepted(); }
    }

    private final Turn[] order = new Turn[LOT + 1];
    private final int cam, steps;

    public SpurTrial(int cam, int first, int flags) {
        this(cam, first, flags, null, 0);
    }

    private SpurTrial(int cam, int first, int flags, SpurTrial prior, int keep) {
        if (cam < 0 || cam > SpurRatchet.PAIRS || first < 0 || first > SpurRatchet.limit(cam)
                || (flags & ~15) != 0) throw new IllegalArgumentException("Invalid fork setting");
        this.cam = cam;
        int tooth = first, front = 0, side = 0;
        if (prior != null) {
            System.arraycopy(prior.order, 0, order, 0, keep);
            Turn turn = prior.order[keep];
            tooth = turn.tooth();
            front = turn.front();
            side = turn.side();
        }
        for (int i = keep; ; i++) {
            boolean due = SpurRatchet.sideDue(cam, tooth);
            boolean bypass = (flags & (BYPASS | UNPLUGGED)) != 0;
            Lane lane = pick(flags, due && !bypass, !bypass && SpurRatchet.permitsOverflow(cam));
            order[i] = new Turn(flags, tooth, front, side, due, lane);
            if (i == LOT || lane == Lane.WAIT) {
                steps = i == LOT ? 2 * LOT + 1 : 2 * (i + 1);
                return;
            }
            if (lane == Lane.SIDE) side++;
            else front++;
            if (!bypass) tooth = SpurRatchet.after(cam, tooth, lane == Lane.SIDE);
        }
    }

    private static Lane pick(int flags, boolean side, boolean spill) {
        if ((flags & (side ? SIDE_CLOSED : FRONT_CLOSED)) == 0) return side ? Lane.SIDE : Lane.FRONT;
        if (spill && (flags & (side ? FRONT_CLOSED : SIDE_CLOSED)) == 0) return side ? Lane.FRONT : Lane.SIDE;
        return Lane.WAIT;
    }

    public int cam() { return cam; }
    public int steps() { return steps; }
    public int ticks(boolean fast) { return steps * BeltTransfer.stepTicks(fast); }
    public boolean blocked() { return steps < 2 * LOT + 1; }
    public int contacts() { return Math.min(LOT, steps / 2); }
    public Turn turn(int i) {
        if (i < 0 || i >= contacts()) throw new IllegalArgumentException("No such arrival");
        return order[i];
    }

    public double contact(int i) {
        if (i < 0 || i >= contacts()) throw new IllegalArgumentException("No such arrival");
        return 2.0 * (i + 1) / steps;
    }

    public SpurTrial flip(double at, int flag) {
        var now = at(at).next();
        int next = now.flags() ^ flag;
        if (now.accepted() == LOT) return new SpurTrial(cam, 0, next);
        return new SpurTrial(cam, order[0].tooth(), next, this, now.accepted());
    }

    public Reading at(double phase) {
        double elapsed = Math.clamp(phase, 0, 1) * steps;
        // Equalize a float-valued JEI cursor with an exact arrival edge.
        if (Math.abs(elapsed - Math.rint(elapsed)) < 2e-6) elapsed = Math.rint(elapsed);
        boolean waiting = blocked() && elapsed == steps;
        boolean finished = !blocked() && elapsed == steps;
        int count = (int)elapsed / 2 - (waiting ? 1 : 0);
        var next = order[count];
        double within = elapsed - 2 * count;
        boolean approach = within >= 1 && count < LOT;
        Lane lane = count > 0 && within < 1 ? order[count - 1].lane() : Lane.WAIT;
        return new Reading(LOT - count - (approach ? 1 : 0),
                next.front() - (lane == Lane.FRONT ? 1 : 0),
                next.side() - (lane == Lane.SIDE ? 1 : 0),
                next, elapsed, waiting, finished, approach, lane, approach ? within - 1 : within);
    }
}
