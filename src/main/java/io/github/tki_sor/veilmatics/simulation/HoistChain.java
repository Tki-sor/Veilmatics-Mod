package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.simulation.OverheadTravel.Phase;

/// The motor owns one set of tongs. Store the two measured chain lengths
/// on that trolley, never on a warehouse it may not be able to see.
/// A depth of two is the original short stroke, including its costs and
/// spring return. Each further block winds on a separate, paid detent.
/// Index names the interval already started; reloading cannot bill it twice.
public record HoistChain(int pickup, int delivery, int index) {
    public static final int SHALLOW = 2;
    public static final int DEEP = 5;
    public static final HoistChain STANDARD = new HoistChain(SHALLOW, SHALLOW, 0);

    public HoistChain {
        if (pickup < SHALLOW || pickup > DEEP || delivery < SHALLOW || delivery > DEEP
                || index < 0 || index > DEEP - SHALLOW)
            throw new IllegalArgumentException("winch detent");
    }

    public HoistChain first() {
        return index == 0 ? this : new HoistChain(pickup, delivery, 0);
    }

    public int depth(Phase phase) {
        return switch (phase) {
            case PICK, DESCEND, ABORT -> pickup;
            case LOWER, OPEN -> delivery;
            default -> SHALLOW;
        };
    }

    public boolean valid(OverheadTravel step) {
        if (step.phase() == Phase.HOME) return equals(STANDARD);
        if (step.phase() == Phase.PICK && step.origin() == 0 && pickup != SHALLOW) return false;
        return index <= depth(step.phase()) - SHALLOW;
    }

    public boolean extendsStroke(Phase phase) {
        return index < depth(phase) - SHALLOW;
    }

    public int extensionCost(Phase phase) {
        if (!extendsStroke(phase)) throw new IllegalStateException("end stop");
        return switch (phase) {
            case PICK -> OverheadTravel.FULL_J;
            case OPEN, ABORT -> OverheadTravel.EMPTY_J;
            case DESCEND, LOWER -> 0;
            default -> throw new IllegalStateException("not a vertical movement");
        };
    }

    public HoistChain extend(Phase phase) {
        if (!extendsStroke(phase)) throw new IllegalStateException("end stop");
        return new HoistChain(pickup, delivery, index + 1);
    }

    /// The short bite is 9¼ pixels. Extra windings are full blocks, not
    /// the same animation stretched over a five-storey shaft.
    public float payout(OverheadTravel travel, float progress) {
        float shortDrop = 9.25F;
        int extra = depth(travel.phase()) - SHALLOW;
        float stroke = travel.lowered(progress);
        if (extra == 0) return shortDrop * stroke;
        float t = Math.clamp(progress, 0, 1);
        float ease = t * t * (3 - 2 * t);
        if (travel.phase() == Phase.DESCEND || travel.phase() == Phase.LOWER) {
            return index == 0 ? shortDrop * stroke : shortDrop + 16 * (index - 1 + ease);
        }
        // The first motion closes (or opens) the tongs before drawing line.
        if (index == 0) return shortDrop + 16 * (extra - 1 + stroke);
        return index == extra ? shortDrop * (1 - ease) : shortDrop + 16 * (extra - index - ease);
    }

    public float grip(OverheadTravel travel, float progress) {
        return travel.grip(index == 0 ? progress : 1);
    }
}
