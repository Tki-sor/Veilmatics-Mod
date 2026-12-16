package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

import org.jspecify.annotations.Nullable;

/// One isolated condenser, one wet seat, one continuously requested boiler.
/// This is a counterfactual meter: no world, inventory or capability access.
/// Cooling precedes each new heat offer. The wet pump first runs a tick
/// after a real charge and consumes only the water above the selected floor.
public final class MistTrial {
    public static final int PERIOD = STEAM_BATCH_J * TICKS_PER_SECOND / STEAM_W;
    public static final int TICKS = PERIOD * 4;
    public static final int DRY_STEPS = FULL_LOAD_FACES * FACE_W / DUCT_W;

    public record Setup(int waterMb, int floorMb, int residualJ, int drySteps, boolean blocked, boolean flush) {
        public Setup {
            waterMb = Math.clamp(waterMb, 0, TowerHead.MAX_MB);
            floorMb = Math.clamp(floorMb, 0, RESERVE_MB);
            residualJ = Math.clamp(residualJ, 0, MAX_HEAT_J);
            drySteps = Math.clamp(drySteps, 0, 6 * MAX_FINS * 2);
        }

        public Setup opposite() { return new Setup(waterMb, floorMb, residualJ, drySteps, blocked, !flush); }
        public int dryW() { return drySteps * DUCT_W; }
        public int protectedMb() { return Math.max(MIN_WATER_MB, floorMb); }
    }

    public record Sample(int waterMb, int heatJ, int fired, int wetJ, int airJ, int sprayMb,
                         int lastShot, int lastDose, boolean waiting) {
        public boolean wet(int tick) { return lastDose > 0 && tick >= lastShot && tick - lastShot < WetCurtain.PERIOD; }
        public int capacityJ() { return Math.min(waterMb, RESERVE_MB) * HEAT_PER_BATCH_J / MIN_WATER_MB; }
    }

    private final Setup setup;
    private final Sample[] curve = new Sample[TICKS + 1];
    private final Sample comparison;
    public MistTrial(Setup settings) {
        setup = settings;
        run(settings, curve);
        comparison = run(settings.opposite(), null);
    }
    public Setup setup() { return setup; }
    public Sample at(int tick) { return curve[Math.clamp(tick, 0, TICKS)]; }
    public Sample other() { return comparison; }
    public static int tick(double fraction) { return Math.clamp(Math.round(fraction * TICKS), 0, TICKS); }

    private static Sample run(Setup s, Sample @Nullable [] samples) {
        int water = s.waterMb(), heat = s.residualJ(), wetJ = 0, airJ = 0;
        int nextBatch = 0, fired = 0, lastShot = -WetCurtain.PERIOD, lastDose = 0;
        for (int t = 0; t <= TICKS; t++) {
            int base = Math.min(RESERVE_MB, water);
            var jacket = new CondensingJacket(base, heat, 0, s.drySteps());
            if (t != 0) {
                int cooled = jacket.afterTicks(1);
                airJ += heat - cooled;
                heat = cooled;
                jacket = new CondensingJacket(base, heat, 0, s.drySteps());
                if (!s.blocked() && t >= lastShot + WetCurtain.PERIOD) {
                    int dose = WetCurtain.draw(jacket, s.flush(), water, s.floorMb());
                    if (dose > 0) {
                        water -= dose;
                        int rest = WetCurtain.after(heat, dose);
                        wetJ += heat - rest;
                        heat = rest;
                        lastShot = t;
                        lastDose = dose;
                        jacket = new CondensingJacket(Math.min(RESERVE_MB, water), heat, 0, s.drySteps());
                    }
                }
            }
            // The end mark belongs to the previous interval, not a fifth fire.
            if (t < TICKS && t >= nextBatch && jacket.canAccept()) {
                heat += HEAT_PER_BATCH_J;
                fired++;
                nextBatch = t + PERIOD;
            }
            if (samples != null || t == TICKS) {
                var step = new Sample(water, heat, fired, wetJ, airJ, s.waterMb() - water,
                        lastShot, lastDose, t >= nextBatch && !jacket.canAccept());
                if (samples != null) samples[t] = step;
                if (t == TICKS) return step;
            }
        }
        throw new AssertionError("Missing final point");
    }
}
