package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.OverheadTravel.*;

import java.util.ArrayList;
import java.util.List;

/// A cutaway of two marked bays on a six-span runway. The receiving tray
/// can fill after departure. Its contents are not part of this consignment;
/// until the jaws open, all four trays belong to the trolley alone.
public final class HoistRun {
    public static final int FROM = 2, TO = 6;
    public static final int DELAY_TICKS = 60;
    public enum Owner { SOURCE, HOOK, RECEIVER }

    public record Beat(OverheadTravel car, HoistChain chain, int drawnJ, int usedJ, boolean waiting) {
        public Owner owner() {
            return switch (car.phase()) {
                case RELEASE, SEEK, DESCEND -> Owner.SOURCE;
                case PICK, OUT, LOWER -> Owner.HOOK;
                case OPEN, BACK, PARK -> Owner.RECEIVER;
                default -> throw new IllegalStateException("not a delivery step");
            };
        }
        public float vertical(float time) { return chain.payout(car, waiting ? 1 : time); }
        public float grip(float time) { return chain.grip(car, waiting ? 1 : time); }
    }

    private final List<Beat> roll;
    private final int receipt;
    private final int capture;

    public HoistRun(int source, int receiver, boolean filled) {
        var drum = new HoistChain(source, receiver, 0);
        var next = OverheadTravel.approach(FROM);
        var log = new ArrayList<Beat>();
        int cost = 0, labour = 0;
        int pickup = -1, arrival = -1;
        // Release first verifies that the empty carriage can depart. This is
        // a real grid draw, but the first step on the rail reuses that credit.
        int credit = 0;
        while (next.phase() != Phase.HOME) {
            int draw = log.isEmpty() ? EMPTY_J : Math.max(0, cost - credit);
            credit += draw - cost;
            labour += cost;
            if (next.phase() == Phase.PICK && pickup == -1) pickup = log.size();
            if (next.phase() == Phase.OPEN && arrival == -1) arrival = log.size();
            log.add(new Beat(next, drum, draw, labour, false));
            if (drum.extendsStroke(next.phase())) {
                cost = drum.extensionCost(next.phase());
                drum = drum.extend(next.phase());
                continue;
            }
            if (filled && next.phase() == Phase.LOWER) {
                for (int t = 0; t < DELAY_TICKS; t += PERIOD)
                    log.add(new Beat(next, drum, 0, labour, true));
            }
            cost = next.nextCost();
            drum = drum.first();
            next = next.phase() == Phase.DESCEND ? next.collect(TO) : next.advance();
        }
        roll = List.copyOf(log);
        capture = pickup;
        receipt = arrival;
    }

    public int size() { return roll.size(); }
    public Beat beat(int index) { return roll.get(index); }
    public int pickupTick() { return capture * PERIOD; }
    public int arrivalTick() { return receipt * PERIOD; }
    public int ticks() { return size() * PERIOD; }
    public int energyJ() { return roll.getLast().usedJ(); }
}
