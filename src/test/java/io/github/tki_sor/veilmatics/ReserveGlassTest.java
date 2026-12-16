package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import io.github.tki_sor.veilmatics.simulation.SaddleTrial;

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

    private static void saddle() {
        check(SaddleTrial.ARCH_MB == 12_785, SaddleTrial.ARCH_MB);
        check(SaddleTrial.PLAIN_MB == 6_065, SaddleTrial.PLAIN_MB);
        for (var view : SaddleTrial.View.values()) {
            for (int n = 0; n <= ProcessWater.RESERVE_MB; n++) {
                var column = view.settle(n);
                check(column.inlet() == (n >= 6_065), n);
                check(column.through() == (n >= view.firstWet()), n);
                check(column.height() == (float)(ReserveGlass.surface(n) - .5), n);
                check(column.volume() == n, n);
            }
            int glimpses = 0;
            for (int t = 0; t <= SaddleTrial.TICKS; t++) {
                double phase = (double)t / SaddleTrial.TICKS;
                var pulse = view.pulse(phase, true);
                check(0 <= pulse.tail() && pulse.tail() <= pulse.front() && pulse.front() <= 1, t);
                check(!view.pulse(phase, false).flowing(), t);
                check(!pulse.hot() || view != SaddleTrial.View.SHARED, t);
                check(!pulse.refused() || view == SaddleTrial.View.SHARED, t);
                if (pulse.hot() || pulse.refused()) {
                    check(pulse.tail() <= .5 && pulse.front() >= .5, t);
                    glimpses++;
                }
            }
            check(glimpses > 0, glimpses);
        }
    }

    public static void main(String[] args) {
        saddle();
        check(state(6064) == 0 && state(6065) == 1, 6065);
        check(state(9935) == 1 && state(9936) == 2, 9936);
        int up = sweep(0, 1), down = sweep(ProcessWater.RESERVE_MB, -1);
        check(up == down && up <= 32, up);
        System.out.println("ReserveGlass: 32000 fill/drain steps, " + up + " updates each way");
    }
}
