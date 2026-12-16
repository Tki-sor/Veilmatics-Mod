package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.ProcessWater.CAPACITY_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.ELECTROLYSIS_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

/// Rehearsal at one tee. Both etchers start on the same electrical edge;
/// this test stand powers them independently, keeps their feed stocked
/// and empties each outlet unless the operator closes its copper tray.
/// A stroke is ONE terminal transfer, not an inferred flow per pipe.
public final class BranchTrial {
    public static final int STEP = RelayGear.TICKS;
    public static final int TICKS = 40 * Electrical.TICKS_PER_SECOND;
    public static final int LENGTH = TICKS / STEP;
    public static final int START = 4 * Electrical.TICKS_PER_SECOND / STEP;
    public static final int REOPEN = 34 * Electrical.TICKS_PER_SECOND / STEP;
    public static final int SUPPLY = 0, WEST = 1, EAST = 2;
    public static final int LOADS = CAPACITY_MB / ELECTROLYSIS_MB;

    public enum Fault {
        CLEAR, WEST_CLOSED, EAST_CLOSED, WEST_FULL, EAST_FULL;

        public boolean closes(int side) { return side == WEST ? this == WEST_CLOSED : this == EAST_CLOSED; }
        public boolean jams(int side) { return side == WEST ? this == WEST_FULL : this == EAST_FULL; }
        public Fault next(int side) {
            if (jams(side)) return CLEAR;
            if (side == WEST) return closes(side) ? WEST_FULL : WEST_CLOSED;
            return closes(side) ? EAST_FULL : EAST_CLOSED;
        }
        private static final Fault[] ALL = values();
        public static Fault of(int index) { return index >= 0 && index < ALL.length ? ALL[index] : CLEAR; }
    }

    public record Setup(Fault fault, int gear, int left, int right, boolean boosted) {
        public Setup {
            left = Math.clamp(left, 0, LOADS);
            right = Math.clamp(right, 0, LOADS);
            gear = Math.clamp(gear, 0, 2);
        }
        public RelayGear pump() { return RelayGear.at(gear); }
        public int cycle() { return Electrical.workshopTicks(boosted) / STEP; }
        public int starting(int side) { return (side == WEST ? left : right) * ELECTROLYSIS_MB; }
    }

    public record Bath(int mb, int work, int count, int received, boolean finished,
                       boolean closed, boolean jammed, VaneWindow.Sample meter) {
        public boolean dry() { return !jammed && mb < ELECTROLYSIS_MB; }
        public boolean coasting() { return closed && !dry(); }
    }
    public record Beat(int stock, int spent, Bath west, Bath east, VaneWindow.Sample supply) {
        public Bath at(int side) { return side == WEST ? west : east; }
        public VaneWindow.Sample meter(int side) { return side == SUPPLY ? supply : at(side).meter(); }
        public int moved() { return west.received + east.received; }
    }

    private static final class Cell {
        final int side;
        final VaneWindow meter = new VaneWindow();
        int mb, count, work, received;
        boolean finished, closed, jammed;

        Cell(int side, Setup setup) {
            this.side = side;
            mb = setup.starting(side);
            meter.sample(0);
        }

        int room() { return closed ? 0 : CAPACITY_MB - mb; }
        void admit(int amount, long tick) {
            received = amount;
            mb += amount;
            meter.note(tick, true, false, amount);
        }
        int run(Fault fault, int cycle) {
            closed = fault.closes(side);
            jammed = fault.jams(side);
            finished = false;
            if (jammed || mb < ELECTROLYSIS_MB) return 0;
            // As on the machine, water is not billed until both outputs fit.
            if (++work == cycle) {
                work = 0;
                mb -= ELECTROLYSIS_MB;
                ++count;
                finished = true;
            }
            return Electrical.ELECTROLYSIS_J / cycle;
        }
        Bath snapshot(int tick) {
            return new Bath(mb, work, count, received, finished, closed, jammed, meter.sample(tick));
        }
    }

    private final Setup setup;
    private final Beat[] tape = new Beat[LENGTH];

    public BranchTrial(Setup setup) {
        this.setup = setup;
        Cell west = new Cell(WEST, setup), east = new Cell(EAST, setup);
        var supply = new VaneWindow();
        supply.sample(0);
        int stock = RESERVE_MB, spent = 0;
        for (int k = 0; k < LENGTH; ++k) {
            int tick = (k + 1) * STEP;
            Fault fault = k >= START && k < REOPEN ? setup.fault : Fault.CLEAR;
            spent += west.run(fault, setup.cycle()) + east.run(fault, setup.cycle());

            // One non-reserve group, west traced first on a tie. Match the
            // actual terminal ordering: satisfy the smaller deficit first
            // and leave indivisible mB for the emptier receiver.
            Cell first = west.room() <= east.room() ? west : east;
            Cell next = first == west ? east : west;
            int packet = Math.min(setup.pump().packetMb, stock);
            int small = Math.min(first.room(), packet / 2);
            first.admit(small, tick);
            next.admit(Math.min(next.room(), packet - small), tick);
            int sent = west.received + east.received;
            supply.note(tick, false, false, sent);
            stock -= sent;
            spent += sent * RelayGear.J_PER_MB;
            tape[k] = new Beat(stock, spent, west.snapshot(tick), east.snapshot(tick), supply.sample(tick));
        }
    }

    public Setup setup() { return setup; }
    public static int index(double phase) { return Math.clamp((int)(phase * LENGTH), 0, LENGTH - 1); }
    public Beat beat(int k) { return tape[k]; }
    public Beat at(double phase) { return beat(index(phase)); }

    /// The hub searches for the next *cause*, not every normal pump rest.
    public int next(int k, int side, VaneWindow.Trip setting) {
        for (int jump = 1; jump <= LENGTH; jump++) {
            int i = (k + jump) % LENGTH;
            if (i == 0 || i == START || i == REOPEN) return i;
            var a = tape[i - 1];
            var b = tape[i];
            if ((a.stock > 0 && b.stock == 0)
                    || a.meter(side).tripped(setting) != b.meter(side).tripped(setting)
                    || a.west.dry() != b.west.dry() || a.east.dry() != b.east.dry()) return i;
        }
        return 0;
    }
}
