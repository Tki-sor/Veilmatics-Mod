package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.simulation.TankLink.Side;
import java.util.Random;

public final class TankLinkTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Equalizing Valve");
    }

    public static void main(String[] args) {
        var a = new Side(12_000, 16_000, 0);
        var b = new Side(12_000, 32_000, 0);
        check(TankLink.stroke(a, b, true) == 0); // Equal height, not equal fill percentage.
        check(TankLink.stroke(new Side(22_000, 32_000, 0), new Side(16_000, 16_000, 0), true) == 0);
        check(TankLink.stroke(new Side(8_100, 16_000, 0), new Side(6, 16_000, 0), false) == 100);
        check(TankLink.stroke(new Side(8_100, 16_000, 0), new Side(6, 16_000, 0), true) == 500);
        check(TankLink.stroke(new Side(8_100, 16_000, 8_000), new Side(6, 16_000, 0), true) == 100);

        // The guide is a one-shot experiment, not an infinite source.
        var usual = TankLinkTrial.Setup.usual();
        for (int i = 0; i < 256; i++) {
            boolean side = (i & 1) != 0, shut = (i & 2) != 0;
            int start = 500 * (i / 4 % 49);
            var seed = new TankLinkTrial.Setup(start, 24_000 - start, 1000 * (i % 17),
                    1000 * ((i + 5) % 17), side, shut);
            var guide = new TankLinkTrial(seed);
            int left = seed.left(), right = seed.right();
            for (int n = 0; n <= TankLinkTrial.STEPS; n++) {
                int sent = n == 0 || shut ? 0 : TankLink.stroke(new Side(left, TankLinkTrial.SIZE, seed.reserveLeft()),
                        new Side(right, TankLinkTrial.SIZE, seed.reserveRight()), !side);
                left -= sent;
                right += sent;
                int tick = TankLinkTrial.position(n / (double) TankLinkTrial.STEPS);
                check(guide.at(tick).equals(new TankLinkTrial.Frame(left, right, sent)));
            }
            check(guide.at(Integer.MAX_VALUE).change() == 0);
        }
        check(new TankLinkTrial(usual).at(99).equals(new TankLinkTrial.Frame(6500, 6500, 0)));
        var side = new TankLinkTrial.Setup(usual.left(), usual.right(), 0, 0, true, false);
        check(new TankLinkTrial(side).at(99).equals(new TankLinkTrial.Frame(8000, 5000, 0)));
        var stop = new TankLinkTrial.Setup(usual.left(), usual.right(), 10000, 0, false, false);
        check(new TankLinkTrial(stop).at(99).equals(new TankLinkTrial.Frame(10000, 3000, 0)));

        var random = new Random(0x21E0C7);
        for (int i = 0; i < 32_000; i++) {
            Side left = tower(random), right = tower(random);
            boolean bottom = random.nextBoolean();
            int total = left.volume() + right.volume();
            for (int t = 0; ; t++) {
                int step = TankLink.stroke(left, right, bottom);
                check(step == -TankLink.stroke(right, left, bottom));
                check(Math.abs(step) <= TankLink.STROKE && t <= TowerHead.MAX_MB / TankLink.STROKE + 1);
                if (step == 0) {
                    Side full = left.volume() > right.volume() ? left : right;
                    Side low = full == left ? right : left;
                    check(full.volume() - low.volume() <= 1 || full.volume() <= full.floor()
                            || !bottom && full.volume() <= TankLink.SILL || low.volume() == low.capacity());
                    break;
                }
                Side source = step > 0 ? left : right;
                check(source.volume() - Math.abs(step) >= Math.max(source.floor(), bottom ? 0 : TankLink.SILL));
                int old = left.volume() - right.volume();
                left = new Side(left.volume() - step, left.capacity(), left.floor());
                right = new Side(right.volume() + step, right.capacity(), right.floor());
                int next = left.volume() - right.volume();
                check(Math.abs(next) < Math.abs(old) && (long) next * old >= 0);
                check(left.volume() + right.volume() == total);
            }
        }
    }

    private static Side tower(Random r) {
        int cap = TowerHead.capacity(r.nextInt(TowerHead.COURSES + 1));
        return new Side(r.nextInt(cap + 1), cap, r.nextInt(17) * ProcessWater.BUCKET_MB);
    }
}
