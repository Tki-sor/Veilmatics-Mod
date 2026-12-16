package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.TankLink.*;

/// A pair of one-course towers on the same footing. The playhead samples
/// the server's actual half-second rule, including a partial last stroke.
/// The final second is for reading the stopped pointer. No refills or
/// forced emptying at the end of the animation.
public final class TankLinkTrial {
    public static final int SIZE = TowerHead.capacity(1);
    public static final int STEPS = SIZE / (2 * STROKE) + 2;
    public static final int LENGTH = PERIOD * STEPS;
    public static final int HIGH = 12_500;
    public static final int LOW = 500;

    public record Setup(int left, int right, int reserveLeft, int reserveRight, boolean side, boolean shut) {
        public static Setup usual() { return new Setup(HIGH, LOW, 0, 0, false, false); }
        public Setup {
            left = Math.clamp(left, 0, SIZE);
            right = Math.clamp(right, 0, SIZE);
            reserveLeft = Math.clamp(reserveLeft, 0, TowerHead.BASE_MB);
            reserveRight = Math.clamp(reserveRight, 0, TowerHead.BASE_MB);
        }
    }
    public record Frame(int left, int right, int change) {
        public boolean even() { return Math.abs(left - right) <= 1; }
    }

    private final Setup initial;
    private final Frame[] history = new Frame[STEPS + 1];

    public TankLinkTrial(Setup settings) {
        initial = settings;
        int left = initial.left;
        int right = initial.right;
        history[0] = new Frame(left, right, 0);
        for (int i = 1; i <= STEPS; i++) {
            int delta = initial.shut ? 0 : stroke(new Side(left, SIZE, initial.reserveLeft),
                    new Side(right, SIZE, initial.reserveRight), !initial.side);
            left -= delta;
            right += delta;
            history[i] = new Frame(left, right, delta);
        }
    }

    public Setup initial() { return initial; }
    public Frame at(int index) { return history[Math.clamp(index, 0, STEPS)]; }
    public static int position(double phase) {
        return Math.clamp(Math.round(phase * LENGTH), 0, LENGTH) / PERIOD;
    }
}
