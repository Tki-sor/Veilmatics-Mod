package io.github.tki_sor.veilmatics.simulation.thermal;

import io.github.tki_sor.veilmatics.simulation.Electrical;

/// 非零进度代表炉内的一张铁板。余热以还能交付的钢板数计，包含在制品。
public record AlloyFurnaceRule(int progress, int heat) {
    public static final int STEPS = 8;
    public static final int STEP_TICKS = 10;
    public static final int PLATES_PER_FUEL = 4;

    public AlloyFurnaceRule {
        if (progress < 0 || progress >= STEPS || heat < 0 || heat > PLATES_PER_FUEL) {
            throw new IllegalArgumentException("Invalid furnace progress/heat: " + progress + "/" + heat);
        }
    }

    public boolean needsPlate() {
        return progress == 0;
    }

    public boolean needsFuel() {
        return heat == 0;
    }

    /// 只有已在炉内加热的坯料能在第四步浸淬，过了这一拍就照常冷却。
    public boolean canQuench() {
        return progress + 1 == STEPS / 2 && heat > 0;
    }

    /// Only a billet still in the heating half can benefit from immediate cooling.
    /// A wet induction line delivers the same work in four strokes, not eight half-price strokes.
    public boolean withinQuenchWindow() {
        return progress < STEPS / 2;
    }

    public int electricTicks(boolean wet) {
        return (wet && withinQuenchWindow() ? STEPS / 2 : STEPS) * STEP_TICKS;
    }

    public int thresholdJ(boolean wet) {
        return Electrical.HEATING_J * (progress + 1) * STEP_TICKS / electricTicks(wet);
    }

    /// The in-process energy is already saved by the heater, not a whole free fuel charge.
    /// Changing water supply, pausing or reloading cannot cause a partially heated plate
    /// to be delivered before its entire cost has been paid.
    public AlloyFurnaceRule electric(int storedJ, boolean wet) {
        if (heat != 0 || storedJ < thresholdJ(wet)) return this;
        return new AlloyFurnaceRule((progress + 1) * STEP_TICKS == electricTicks(wet) ? 0 : progress + 1, 0);
    }

    public AlloyFurnaceRule quench() {
        return canQuench() ? new AlloyFurnaceRule(0, heat - 1) : this;
    }

    public AlloyFurnaceRule next(boolean enabled, boolean plateAvailable, boolean fuelAvailable) {
        if (!enabled || (needsPlate() && !plateAvailable) || (needsFuel() && !fuelAvailable)) {
            return this;
        }
        int available = needsFuel() ? PLATES_PER_FUEL : heat;
        return progress + 1 == STEPS
                ? new AlloyFurnaceRule(0, available - 1)
                : new AlloyFurnaceRule(progress + 1, available);
    }
}
