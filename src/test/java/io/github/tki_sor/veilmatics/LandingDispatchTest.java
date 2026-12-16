package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.LandingDispatch;
import io.github.tki_sor.veilmatics.simulation.LiftKinematics;

/// A keyed stop must never leak its order to ordinary storage at the same stop.
/// Saturation, disarm by redstone, and cyclic fairness are independent decisions.
public final class LandingDispatchTest {
    private static void check(boolean b) {
        if (!b) throw new AssertionError();
    }

    public static void main(String[] args) {
        int routes = 0;
        for (int keys = 0; keys < 16; keys++) {
            for (int ordinary = 0; ordinary < 16; ordinary++) {
                for (int free = 0; free < 16; free++) {
                    for (int first = 0; first < 4; first++) {
                        int options = keys != 0 ? keys : ordinary;
                        int chosen = LandingDispatch.route(keys, ordinary, free, first);
                        if (options == 0) check(chosen == LandingDispatch.RISE);
                        else if ((options & free) == 0) check(chosen == LandingDispatch.WAIT);
                        else {
                            int bits = options & free;
                            int wrapped = (bits | (bits << 4)) >>> first;
                            check(chosen == (Integer.numberOfTrailingZeros(wrapped) + first) % 4);
                            int drawn = 0;
                            for (int i = 0; i < Integer.bitCount(bits); i++) {
                                check((drawn & (1 << chosen)) == 0);
                                drawn |= 1 << chosen;
                                chosen = LandingDispatch.route(keys, ordinary, free, chosen + 1);
                            }
                            check(drawn == bits);
                        }
                        routes++;
                    }
                }
            }
        }
        for (int enabled = 0; enabled < 16; enabled++) {
            var result = LandingDispatch.route(enabled & 2, enabled & 8, 8, 0);
            check(result == ((enabled & 2) != 0 ? LandingDispatch.WAIT
                    : (enabled & 8) != 0 ? 3 : LandingDispatch.RISE));
        }
        check(LiftKinematics.catchOffset(0) == -1);
        check(LiftKinematics.catchOffset(1) == .5F);
        check(LiftKinematics.forkHeight(-1) == LiftKinematics.rise(1, false, true));
        check(LiftKinematics.forkHeight(0) == ConveyorMotion.DECK);
        for (int before = 0; before < 2; before++) for (int after = 0; after < 2; after++) {
            float entry = LiftKinematics.rise(0, before == 1, after == 1);
            check(entry == LiftKinematics.rise(1, false, before == 1) - 1);
            float last = entry, x = -1, y = LiftKinematics.LIP, retracted = 0;
            for (int frame = 0; frame <= 1024; frame++) {
                float t = frame / 1024F;
                float lift = LiftKinematics.rise(t, before == 1, after == 1);
                check(lift >= last && lift <= 1);
                last = lift;
                float forward = LiftKinematics.catchOffset(t);
                float height = LiftKinematics.forkHeight(forward);
                float release = LiftKinematics.returnStroke(forward);
                check(forward >= x && height <= y && height >= ConveyorMotion.DECK);
                check(release >= retracted && release <= 1);
                if (height > ConveyorMotion.DECK) check(release == 0);
                x = forward;
                y = height;
                retracted = release;
            }
            check(retracted == 1);
        }
        System.out.println("Lift landings: " + routes + " dispatches, four continuous deck transitions");
    }
}
