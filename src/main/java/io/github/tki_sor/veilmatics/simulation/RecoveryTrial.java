package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.*;

import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;

/// A timed exercise, not a second energy source. Request a complete 32 kJ firing
/// every four seconds, and skip a refused slot rather than transferring its heat.
/// Each cold start has both water charges, no hot plates and a clear steel outlet.
/// The feed stop is a time, not a number of successful ignitions.
public final class RecoveryTrial {
    public static final int PERIOD = Electrical.STEAM_BATCH_J * Electrical.TICKS_PER_SECOND / Electrical.STEAM_W;
    public static final int SLOTS = 8;
    public static final int END = SLOTS * PERIOD;
    public static final int TICKS = END + Electrical.TICKS_PER_SECOND;
    public static final int AREAS = 4; // other faces: boiler and bank
    private static final int UNIT = HEAT_PER_BATCH_J;
    public record Trace(int tick, int fires, int hot, int jacketJ, int lostJ,
                        int stroke, int steel, int pickedAt, int spentAt) {
        public boolean fired(int slot) { return slot >= 0 && slot < SLOTS && (fires & 1 << slot) != 0; }
        public int inUse() { return steel + (stroke == 0 ? 0 : 1); }
        public int bankJ() { return hot * UNIT; }
        public int slot() { return Math.min(tick / PERIOD, SLOTS - 1); }
        public int powerJ() { return Integer.bitCount(fires) * Electrical.STEAM_BATCH_J; }
    }
    private final Trace[] strip = new Trace[END + 1];
    private final int delay, vents;
    private final boolean locked;

    public RecoveryTrial(int delay, int vents, boolean locked) {
        if (delay < 0 || delay > SLOTS || vents < 0 || vents > AREAS)
            throw new IllegalArgumentException("No such gate or cooling face");
        this.delay = delay;
        this.vents = vents;
        this.locked = locked;
        int fires = 0, hot = 0, jacket = 0, lost = 0, steel = 0;
        int picked = -PERIOD, spent = -PERIOD;
        var furnace = new AlloyFurnaceRule(0, 0);
        for (int tick = 0; tick <= END; tick++) {
            if (jacket != 0) {
                int cooled = new CondensingJacket(MIN_WATER_MB, jacket, vents).afterTicks(1);
                lost += jacket - cooled;
                jacket = cooled;
            }
            if (!locked && tick == spent + REARM_TICKS && jacket >= UNIT && hot < BANK_SIZE) {
                // The world's discharge tick only transfers an intact charge.
                hot++;
                jacket -= UNIT;
                picked = tick;
            }
            if (tick < END && tick % PERIOD == 0
                    && new CondensingJacket(MIN_WATER_MB, jacket, vents).canAccept()) {
                fires |= 1 << (tick / PERIOD);
                if (!locked && hot < BANK_SIZE) {
                    hot++;
                    picked = tick;
                } else jacket += UNIT;
            }
            if (tick > 0 && tick % AlloyFurnaceRule.STEP_TICKS == 0) {
                // A billet is offered on the first stroke AFTER the gate opens;
                // thus the fourth capsule and the sale are distinct visible events.
                if (!locked && hot == BANK_SIZE && furnace.needsPlate()
                        && tick > delay * PERIOD && tick > picked) {
                    hot = 0;
                    spent = tick;
                    furnace = new AlloyFurnaceRule(0, 1);
                }
                boolean started = !furnace.needsFuel();
                furnace = furnace.next(true, true, false);
                if (started && furnace.needsPlate()) steel++;
            }
            strip[tick] = new Trace(tick, fires, hot, jacket, lost, furnace.progress(), steel, picked, spent);
        }
    }

    public int delay() { return delay; }
    public int vents() { return vents; }
    public boolean locked() { return locked; }
    public Trace tick(int tick) { return strip[Math.clamp(tick, 0, END)]; }
    public Trace at(double phase) { return tick((int) Math.floor(phase * TICKS + .0001)); }
    public static double phase(int tick) { return Math.clamp(tick, 0, END) / (double) TICKS; }
}
