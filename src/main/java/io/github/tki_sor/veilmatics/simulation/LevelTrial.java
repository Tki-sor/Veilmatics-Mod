package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.ProcessWater.BUCKET_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

/// Replay the two-tank installation in packet order. Read the previous
/// stroke, operate the shuttle, then book the measured volume. The time
/// alignment of an installed machine depends on its own sampling phase;
/// this bench deliberately schedules the relay just ahead of the pump.
public final class LevelTrial {
    public static final int LENGTH = 28;
    public static final int TICKS = LENGTH * RelayGear.TICKS;
    public static final int HALF = RelayGear.TICKS;
    public static final int DIAGNOSTIC = 6, RESTORE = 12;
    public static final int CYAN = 1, BRASS = 2;
    public static final int FLOOR = 4;
    public static final int LIMIT_LOW = 15, LIMIT_HIGH = 25;
    public static final int DEFAULT = 20;
    private static final int WATER = 1, CAPACITY = 2;
    private static final ReserveValve RESERVE = new ReserveValve(FLOOR);

    public record Setup(int primeA, int primeB, int gear, int notch, int cut, boolean direct) {
        public Setup {
            primeA = Math.clamp(primeA, 0, RESERVE_MB / BUCKET_MB);
            primeB = Math.clamp(primeB, 0, RESERVE_MB / BUCKET_MB);
            gear = Math.clamp(gear, 0, 2);
            notch = Math.clamp(notch, LIMIT_LOW, LIMIT_HIGH);
            cut = Math.clamp(cut, 0, 3);
        }
        public Deviation dial() { return new Deviation(notch, Deviation.Side.CYAN, 0); }
        public RelayGear speed() { return RelayGear.at(gear); }
    }

    public record Beat(int cyan, int brass, int tank, Deviation.Result dial, int branch,
                       int amount, boolean changed) {
        public int spent() { return (RESERVE_MB - tank) * RelayGear.J_PER_MB; }
        public boolean dry() { return RESERVE.available(tank) == 0; }
    }

    private final Setup setup;
    private final Beat[] film = new Beat[LENGTH];

    public LevelTrial(Setup setup) {
        this.setup = setup;
        int a = setup.primeA * BUCKET_MB, b = setup.primeB * BUCKET_MB, source = RESERVE_MB;
        var speed = setup.speed();
        var dial = setup.dial();
        int hold = 0, previous = 0;
        for (int t = 0; t < LENGTH; ++t) {
            int fault = t >= DIAGNOSTIC && t < RESTORE ? setup.cut : 0;
            // Closing either clutch gives no sample, not a false reading
            // of zero. On fault 3 one display is set to capacity instead.
            var mark = dial.compare(fault == CYAN ? 0 : WATER, a,
                    fault == BRASS ? 0 : fault == 3 ? CAPACITY : WATER, fault == 3 ? RESERVE_MB : b, hold);
            hold = mark.stamp();
            int lane = mark.broken() ? 0 : mark.high() && !setup.direct ? BRASS : CYAN;
            int room = lane == 0 ? 0 : RESERVE_MB - (lane == CYAN ? a : b);
            int amount = speed.demandMb(room, RESERVE.available(source));
            // Both outputs share a single input. Pump no water while the
            // roof contact is high, or the called output cannot receive.
            film[t] = new Beat(a, b, source, mark, lane, amount, previous != lane);
            previous = lane;
            if (lane == CYAN) a += amount;
            if (lane == BRASS) b += amount;
            source -= amount;
        }
    }

    public Setup setup() { return setup; }
    public Beat beat(int index) { return film[Math.clamp(index, 0, LENGTH - 1)]; }
    public static int index(double phase) { return Math.clamp((int) (phase * LENGTH), 0, LENGTH - 1); }
    public Beat at(double phase) { return beat(index(phase)); }

    public int next(int after) {
        for (int i = 1; i < LENGTH; ++i) {
            int t = (after + i) % LENGTH;
            if (beat(t).changed() || t > 0 && beat(t).amount() == 0 && beat(t - 1).amount() > 0) return t;
        }
        return 0;
    }
}
