package io.github.tki_sor.veilmatics.simulation;

/// Compare a single order across an empty lane. Start with parts on hand,
/// include the first belt pickup and both presses, but not starvation, redstone
/// or a wait for space at the receiver. This is not sustained plant throughput.
public record BandTransit(int pieces, boolean fast) {
    public static final int SEGMENTS = 7;

    public BandTransit {
        pieces = BandingCycle.count(pieces);
    }

    public int step() { return BeltTransfer.stepTicks(fast); }
    public int lane() { return (int) BeltTransfer.firstTicks(SEGMENTS, fast); }
    public int loose() { return (int) BeltTransfer.finishTicks(pieces, 1, SEGMENTS, fast); }
    public int sealed() { return 2 * BandingCycle.CYCLE_TICKS + lane(); }
    public int energy() { return 2 * BandingCycle.CYCLE_J; }
    public int saved() { return loose() - sealed(); }

    /// N loose items need N-1 more intervals than a parcel. Find the first
    /// batch that repays both tool cycles, excluding a tie.
    public int threshold() { return 2 + BandingCycle.CYCLE_TICKS / step(); }

    public int looseReceived(int tick) {
        return Math.min(pieces, (int) BeltTransfer.delivered(tick, SEGMENTS, fast));
    }

    /// Position of the *one* parcel between two presses. It stays at the
    /// first jaw for the pickup interval and then travels seven pitches.
    public float position(float time) {
        return Math.clamp((time - BandingCycle.CYCLE_TICKS - step()) / (lane() - step()), 0, 1);
    }

    /// A jaw rises and falls on two paid half-cycles. The second one
    /// cannot start until the parcel physically reaches its receiver.
    public float closure(float time, boolean receiver) {
        float local = receiver ? time - BandingCycle.CYCLE_TICKS - lane() : time;
        return Math.max(0, 1 - Math.abs(local / BandingCycle.TICKS - 1));
    }
}
