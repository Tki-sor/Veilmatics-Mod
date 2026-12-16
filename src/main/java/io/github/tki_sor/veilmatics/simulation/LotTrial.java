package io.github.tki_sor.veilmatics.simulation;

/// A one-block dry run from a stocked source into a free store. The optional
/// closed door refuses five consecutive handoff attempts. No transfer is
/// guessed while the door is closed and no further input fits the single tray.
public final class LotTrial {
    public static final int STEP = BeltTransfer.STANDARD_TICKS;
    public static final int INTERVAL = STEP * 2;
    public static final int SHUT_FOR = STEP * 5;
    public static final int RUN_OUT = STEP * 3;

    private final LotTicket[] milestones;
    private final int goal, blockAt, reopenAt, ticks;

    public LotTrial(int goal, boolean pinch) {
        if (goal < 0 || goal > LotTicket.MAX) throw new IllegalArgumentException("Bad lot size");
        this.goal = goal;
        milestones = new LotTicket[goal + 1];
        if (goal > 0) {
            milestones[0] = LotTicket.PARKED.preset(goal).rail(true);
            for (int i = 1; i <= goal; i++) milestones[i] = milestones[i - 1].delivered();
        }
        blockAt = pinch && goal > 0 ? Math.ceilDiv(goal, 2) * INTERVAL : -1;
        reopenAt = blockAt < 0 ? -1 : blockAt + SHUT_FOR;
        ticks = goal * INTERVAL + (blockAt < 0 ? 0 : SHUT_FOR) + RUN_OUT;
    }

    public int ticks() { return ticks; }
    public int goal() { return goal; }
    public int blockAt() { return blockAt; }
    public int finishAt() { return ticks - RUN_OUT; }

    public int receipt(int n) {
        int at = Math.clamp(n, 0, goal) * INTERVAL;
        return at + (blockAt >= 0 && at >= blockAt ? SHUT_FOR : 0);
    }

    public int sampleTick(double phase) {
        // The user can seek directly to an exact transfer boundary.
        return Math.clamp((int)Math.floor(ticks * phase + .001), 0, ticks);
    }

    public boolean blocked(int t) { return blockAt >= 0 && t >= blockAt && t < reopenAt; }

    public int delivered(int t) {
        int effective = blockAt < 0 || t < blockAt ? t : blocked(t) ? blockAt - 1 : t - SHUT_FOR;
        return Math.clamp(effective / INTERVAL, 0, goal);
    }

    public int signal(int t) { return goal == 0 ? 0 : milestones[delivered(t)].signal(); }

    /// -1 for an empty tray. A rejected item waits directly against the stop.
    public float belt(double time) {
        int t = (int)Math.floor(time + .001);
        if (goal == 0 || t >= finishAt()) return -1;
        if (blocked(t)) return 1F;
        double age = time - receipt(delivered(t));
        if (age < STEP) return -1;
        return (float)Math.clamp((age - STEP) / STEP, 0D, 1D);
    }

    public double next(double phase) {
        if (goal == 0) return 0;
        int done = delivered(sampleTick(phase));
        return done == goal ? 0 : receipt(done + 1) / (double)ticks;
    }
}
