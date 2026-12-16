package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;

/// Joined and already-present viewers agree on when the glass mouth wets, fills and clears.
public final class ReserveGlassTest {
    private static int state(int volume) {
        double head = ReserveGlass.surface(volume) - .5;
        return head <= -ReserveGlass.RADIUS ? 0 : head < ReserveGlass.RADIUS ? 1 : 2;
    }

    private static void check(boolean pass, int volume) {
        if (!pass) throw new AssertionError("Head at " + volume + " mB");
    }

    private static int sweep(int start, int step) {
        int last = start, sent = 0;
        for (int n = start + step; n >= 0 && n <= ProcessWater.RESERVE_MB; n += step) {
            if (ReserveGlass.changed(n - step, n)) {
                sent++;
                last = n;
            }
            check(state(last) == state(n) && (n == 0) == (last == 0), n);
            check(Math.abs(last - n) < (state(n) == 1 ? 250 : 1000), n);
            check(Math.abs(ReserveGlass.height((float) n / ProcessWater.RESERVE_MB)
                    - ReserveGlass.surface(n)) < 1.E-7, n);
            double crown = .5 + ReserveGlass.CREST - ReserveGlass.RADIUS;
            check((ReserveGlass.surface(last) > crown) == (ReserveGlass.surface(n) > crown), n);
            check(!ReserveGlass.changed(n, n), n);
        }
        return sent;
    }

    public static void main(String[] args) {
        check(state(6064) == 0 && state(6065) == 1, 6065);
        check(state(9935) == 1 && state(9936) == 2, 9936);
        int up = sweep(0, 1), down = sweep(ProcessWater.RESERVE_MB, -1);
        check(up == down && up <= 32, up);
        System.out.println("ReserveGlass: 32000 fill/drain steps, " + up + " updates each way");
    }
}
