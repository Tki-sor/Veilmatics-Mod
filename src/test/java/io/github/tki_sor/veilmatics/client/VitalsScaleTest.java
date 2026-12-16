package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.VitalsScale.*;

/// Verify the real HUD units and both odd/even GUI centers without a client.
public final class VitalsScaleTest {
    private VitalsScaleTest() {}

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] args) {
        for (int width : new int[]{320, 321, 352, 449, 640, 959, 1366}) {
            int x = width / 2;
            int life = x - HALF, hunger = x + HALF - GAUGE;
            check(life >= 0 && hunger + GAUGE <= width);
            check(hunger - (life + GAUGE) == BADGE);
            check(hunger + GAUGE - life == 182);
        }
        for (int label = 1; label <= 144; label++) {
            int digits = readoutWidth(label);
            int meter = trackWidth(digits);
            check(digits >= 30 && meter >= 17);
            int end = ICON + 1 + meter;
            check(end + 2 == GAUGE - digits - 3);
        }
        for (int width : new int[]{17, 28, 34, 68, 180}) {
            for (int max : new int[]{1, 20, 28, 60, 300, 1024}) {
                int last = 0;
                check(fill(width, -1, max) == 0 && fill(width, 0, 0) == 0);
                for (int i = 0; i <= max * 16; i++) {
                    int pixels = fill(width, i / 16d, max);
                    check(pixels >= last && pixels <= width);
                    check((i == 0) == (pixels == 0));
                    check((i == max * 16) == (pixels == width));
                    last = pixels;
                }
                check(fill(width, max + 1, max) == width);
            }
        }
        check(chatLift(320, 320, false, 49, 1) == 11);
        check(chatLift(528, 320, true, 59, 1) == 50);
        check(chatLift(528, 320, true, 72, .5) == 32);
        check(chatLift(960, 320, true, 59, 1) == 0);
        check(chatLift(472, 120, false, 59, 1) == 0);
        check(chatLift(472, 120, true, 59, 1) > 0);
        check(warning(6, 20) && !warning(7, 20) && warning(18, 60));
        check(warning(0, 20) && !warning(20, 20));
    }
}
