package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.List;

/// A reversible contact bench. One drum of clean water is shared by two tanks.
/// The drive advances only on paid relay strokes. Once the red contact closes,
/// a *separate* bench tap transfers the water back. It dwells one millibucket
/// before release, so that a player can step that last drop manually.
public final class FloatSweep {
    public static final int CAPACITY = ProcessWater.RESERVE_MB;
    private static final int RETURN = RelayGear.BOOST.packetMb;
    public enum Stroke { PUMP, CUT, RETURNING, LAST_DROP, RELEASE }
    public record Sample(int tick, int measuredMb, int mark, boolean brake, Stroke stroke) {
        public int otherMb() { return CAPACITY - measuredMb; }
    }
    private final FloatContact contact;
    private final RelayGear gear;
    private final List<Sample> points = new ArrayList<>();
    private final int cutAt, returnAt, holdAt, releaseAt;

    public FloatSweep(FloatContact contact, RelayGear gear) {
        this.contact = contact;
        this.gear = gear;
        int low = contact.lowMb(CAPACITY), high = contact.highMb(CAPACITY);
        int sign = contact.inverted() ? -1 : 1;
        int origin = contact.inverted() ? high : low;
        int amount = origin;
        int tick = 0;
        int mark = contact.latch(FloatContact.INITIAL, amount, CAPACITY);
        points.add(new Sample(tick, amount, mark, false, Stroke.PUMP));
        while (!contact.live(mark)) {
            int stock = sign > 0 ? CAPACITY - amount : amount;
            int charge = gear.demandMb(stock, stock);
            int moved = gear.paidMb(charge, charge * RelayGear.J_PER_MB);
            if (moved <= 0) throw new IllegalStateException("Unreachable float trip");
            amount += sign * moved;
            tick += RelayGear.TICKS;
            mark = contact.latch(mark, amount, CAPACITY);
            boolean brake = contact.live(mark);
            points.add(new Sample(tick, amount, mark, brake, brake ? Stroke.CUT : Stroke.PUMP));
        }
        cutAt = tick;
        returnAt = tick + RelayGear.TICKS;
        int remaining = Math.abs(origin - amount);
        while (remaining > 1) {
            int movement = Math.min(RETURN, remaining - 1);
            amount -= sign * movement;
            remaining -= movement;
            tick += RelayGear.TICKS;
            mark = contact.latch(mark, amount, CAPACITY);
            points.add(new Sample(tick, amount, mark, contact.live(mark),
                    remaining == 1 ? Stroke.LAST_DROP : Stroke.RETURNING));
        }
        holdAt = tick;
        releaseAt = tick + Electrical.TICKS_PER_SECOND;
        mark = contact.latch(mark, origin, CAPACITY);
        points.add(new Sample(releaseAt, origin, mark, contact.live(mark), Stroke.RELEASE));
    }

    public int ticks() { return releaseAt; }
    public int cutAt() { return cutAt; }
    public int holdAt() { return holdAt; }
    public int returnAt() { return returnAt; }
    public FloatContact contact() { return contact; }
    public RelayGear gear() { return gear; }
    public double phase(int tick) { return Math.clamp((double) tick / releaseAt, 0, 1); }
    public Sample at(double phase) {
        int tick = Math.clamp((int) Math.floor(phase * releaseAt + .0001), 0, releaseAt);
        int index = Math.min(tick / RelayGear.TICKS, points.size() - 2);
        return points.get(tick == releaseAt ? points.size() - 1 : index);
    }
}
