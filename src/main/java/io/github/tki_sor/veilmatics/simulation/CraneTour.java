package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;
import java.util.ArrayList;
import java.util.List;

/// A clockwork model of the six-girder example. Each entry covers exactly
/// one dispatch period and records the actual hand-off at its leading edge.
/// No world, slots or simulated item stacks are kept in the process book.
public final class CraneTour {
    public static final int FIRST = 2, SECOND = 4, END = 6;
    public static final int COPPER = 8, IRON = 2;
    public static final int FIRST_STOCK = 1;
    public static final int NEAR_HOLD = 1, FAR_HOLD = 2;

    private final List<Beat> beats;

    public record Beat(OverheadTravel travel, int onHook, boolean iron,
                       int sourceCopper, int sourceIron, int near, int far, int tailCopper, int tailIron,
                       int workJ, int paidJ) {
        public boolean punched(int column) {
            return travel.phase() == Phase.OPEN && travel.span() == column;
        }
    }

    public CraneTour(int nearTarget, int farTarget, int holds, boolean direct) {
        if (nearTarget < 1 || nearTarget > 64 || farTarget < 1 || farTarget > 64 || (holds & ~3) != 0)
            throw new IllegalArgumentException("Invalid replenishment card");
        var line = new Ledger();
        if (direct) {
            line.request(END, COPPER, false);
        } else {
            // A stopped or already full signed bay does not release its kind
            // to an unmarked endpoint. The next bay of that kind can still ask.
            if ((holds & NEAR_HOLD) == 0) line.request(FIRST, nearTarget - FIRST_STOCK, false);
            if ((holds & FAR_HOLD) == 0) line.request(SECOND, farTarget, false);
        }
        line.request(END, IRON, true);
        beats = List.copyOf(line.reel);
    }

    public int ticks() { return beats.size() * OverheadTravel.PERIOD; }
    public int energyJ() { return beats.getLast().paidJ(); }
    public int size() { return beats.size(); }
    public Beat beat(int index) { return beats.get(index); }

    private static final class Ledger {
        final List<Beat> reel = new ArrayList<>();
        int copper = COPPER, iron = IRON, near = FIRST_STOCK, far, endCopper, endIron, paid;

        void request(int column, int target, boolean ferrous) {
            int taken = Math.min(ferrous ? iron : copper, target);
            if (taken <= 0) return;
            if (!reel.isEmpty()) {
                for (int t = 0; t < OverheadTravel.IDLE_TICKS; t += OverheadTravel.PERIOD)
                    emit(OverheadTravel.HOME, 0, false, 0);
            }
            if (ferrous) iron -= taken;
            else copper -= taken;
            var prior = OverheadTravel.HOME;
            for (var car = OverheadTravel.pick(column); car.phase() != Phase.HOME; car = car.advance()) {
                if (car.phase() == Phase.OPEN) {
                    if (column == FIRST) near += taken;
                    else if (column == SECOND) far += taken;
                    else if (ferrous) endIron += taken;
                    else endCopper += taken;
                }
                emit(car, car.loaded() ? taken : 0, ferrous, prior.nextCost());
                prior = car;
            }
        }

        void emit(OverheadTravel car, int cargo, boolean ferrous, int work) {
            paid += work;
            reel.add(new Beat(car, cargo, ferrous, copper, iron, near, far, endCopper, endIron, work, paid));
        }
    }
}
