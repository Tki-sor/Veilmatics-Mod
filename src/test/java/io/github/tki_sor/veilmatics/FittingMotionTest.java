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
        for (int i = 0; i <= 70; ++i) {
            var dock = FittingMotion.dock(i * .1F, 0);
            if (dock.remaining() * 16 - 5.76F < 8 && dock.height() < -.01F ||
                    dock.height() + 4.18F + 1.12F >= 6F)
                throw new AssertionError("blank crossed the deck or outgoing article: " + dock);
        }
        expect(0, FittingMotion.Lip.open(0));
        expect(0, FittingMotion.Lip.open(10));
        for (boolean direct : new boolean[] {false, true}) {
            float previous = 0;
            for (int i = 0; i <= 100; i++) {
                float age = i * .1F;
                float travel = FittingMotion.Lip.intoStore(age, direct);
                if (travel < previous || travel > previous && FittingMotion.Lip.open(age) < .999F)
                    throw new AssertionError("moving through a closed delivery gate at " + age);
                if (direct && age <= 6) expect(0, travel);
                previous = travel;
            }
            if (6.64F + previous - FittingMotion.Lip.WIDTH / 2 <= 8)
                throw new AssertionError("finished piece still on the die after shipment");
        }
        for (int sign : new int[] {-1, 1}) {
            for (var lip : new FittingMotion.Lip[] { FittingMotion.lip(sign, 0, 0),
                    FittingMotion.lip(0, sign, 0), FittingMotion.lip(0, 0, sign) }) {
                expect(0, lip.cargoX(0));
                expect(0, lip.cargoZ(0));
                expect(lip.x(), lip.cargoX(6));
                expect(lip.z(), lip.cargoZ(6000));
                expect(lip.y() + .02F, lip.cargoY(6));
                expect(lip.y() + .02F, lip.cargoY(6000));
                if (lip.dy() == 0) expect(6.64F, lip.x() * lip.dx() + lip.z() * lip.dz());
                else if (Math.signum(lip.y() - 4.71F) != lip.dy()) throw new AssertionError(lip);
                for (int wire = 0; wire <= 60; ++wire) {
                    float age = wire * .1F;
                    if (Math.abs(lip.cargoZ(age)) < 6.52F && lip.cargoY(age) < 5.97F)
                        throw new AssertionError("slide crossed a loaded pocket: " + lip);
                    if (Math.abs(lip.cargoX(age)) > 6.7F || Math.abs(lip.cargoZ(age)) > 6.7F
                            || lip.cargoY(age) < 4.32F || lip.cargoY(age) > 6.35F)
                        throw new AssertionError("slide out of bounds: " + lip);
                    expect(lip.cargoX(age), lip.x() * lip.cargoZ(age) / lip.z());
                }
            }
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
