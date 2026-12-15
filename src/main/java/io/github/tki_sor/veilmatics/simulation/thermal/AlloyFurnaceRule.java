package io.github.tki_sor.veilmatics.simulation.thermal;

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
