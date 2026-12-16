package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import io.github.tki_sor.veilmatics.simulation.FittingMotion.Pose;

/// All programmable 3×3 footprints, including off-centre and sparse custom
/// imprints. A second work set can arrive as the first one leaves.
final class FittingMotionTest {
    private FittingMotionTest() {}

    static void verify() {
        var rest = FittingMotion.sample(0, .25F, .5F, 0, 0);
        expect(0, rest.depth());
        for (int mask = 1; mask < 512; mask++) {
            int last = 31 - Integer.numberOfLeadingZeros(mask);
            var contact = FittingMotion.sample(mask, .75F, .75F, 1, 1);
            checkPoint(last, contact);
            expect(1, contact.depth());
            compare(contact, FittingMotion.sample(mask, .99F, .99F, 2, 2));
            compare(contact, FittingMotion.sample(mask, .75F, 0, 0, 1));
            compare(contact, FittingMotion.sample(mask, .75F, .5F, 0, 0));
            compare(rest, FittingMotion.sample(mask, .5F, .5F, 1, 0));
            var first = FittingMotion.sample(mask, .25F, .25F, 1, 1);
            checkPoint(Integer.numberOfTrailingZeros(mask), first);
            expect(0, first.depth());
            var centre = FittingMotion.sample(mask, .5F, .5F, 1, 1);
            int slot = Math.round((centre.z() / 4 + 1) * 3 + (centre.x() / 4 + 1));
            checkPoint(slot, centre);
            if ((mask & 1 << slot) == 0) throw new AssertionError("drilling air " + mask);
            expect(0, centre.depth());

            Pose seek = rest, release = contact, take = rest, paired = contact;
            for (int step = 0; step <= 256; ++step) {
                float t = step / 256F;
                seek = trace(seek, FittingMotion.sample(mask, t, t, 1, 1));
                release = trace(release, FittingMotion.sample(mask, 0, 0, t, 1));
                take = trace(take, FittingMotion.sample(mask, .5F, .5F, 1, t));
                paired = trace(paired, FittingMotion.sample(mask, .5F, .5F, t, t));
                if (t >= .17F) expect(0, paired.depth());
                expect(0, take.depth());
            }
            compare(contact, seek);
            compare(rest, release);
            compare(centre, take);
            compare(centre, paired);
        }
        System.out.println("Fitting die: 511 imprints; indexed, recoil, docking and overlapping strokes");
    }

    private static Pose trace(Pose previous, Pose p) {
        if (!(Math.abs(p.x()) <= 4 && Math.abs(p.z()) <= 6.25F && p.depth() >= 0 && p.depth() <= 1))
            throw new AssertionError("out of range: " + p);
        if (Math.abs(p.x() - previous.x()) > .26F || Math.abs(p.z() - previous.z()) > .31F
                || Math.abs(p.depth() - previous.depth()) > .13F)
            throw new AssertionError("jump: " + previous + " to " + p);
        return p;
    }

    private static void compare(Pose expected, Pose actual) {
        expect(expected.x(), actual.x());
        expect(expected.z(), actual.z());
        expect(expected.depth(), actual.depth());
    }
    private static void checkPoint(int slot, Pose p) {
        expect(4 * (slot % 3 - 1), p.x());
        expect(4 * (slot / 3 - 1), p.z());
    }
    private static void expect(float value, float actual) {
        if (!Float.isFinite(actual) || Math.abs(actual - value) > .0001F)
            throw new AssertionError(value + " != " + actual);
    }
}
