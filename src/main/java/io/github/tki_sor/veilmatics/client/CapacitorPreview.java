package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.CapacitorBankBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CAPACITOR_BANK;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_ACCUMULATOR;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

/// One box and three cabinets. The server fills the nearest cards first
/// and drains them in reverse; the same folded path reads from every angle.
final class CapacitorPreview {
    private static final int SLOTS = PowerAccumulatorBlock.CAPACITY;
    private static final BlockState[] CORNER = plates(WEST, UP, SOUTH);
    private static final BlockState[] TOP = plates(DOWN);
    private static final BlockState[] FOOT = plates(NORTH);

    private CapacitorPreview() {}

    private static BlockState[] plates(Direction... links) {
        var plate = CAPACITOR_BANK.get().defaultBlockState();
        for (var side : links) plate = plate.setValue(PROPERTY_BY_DIRECTION.get(side), true);
        var steps = new BlockState[SLOTS + 1];
        for (int n = 0; n <= SLOTS; n++) steps[n] = plate.setValue(CapacitorBankBlock.CHARGE, n);
        return steps;
    }

    static void draw(Canvas c, float tick) {
        /// Start at a partially charged stack. Speed up both halves equally:
        /// the incoming 4 kW ramps twice as slowly as the 8 kW outlet.
        int interval = Electrical.STORAGE_STEP_J * 20 / Electrical.CHARGE_W;
        int capacity = SLOTS * 4;
        int cycle = capacity * interval * 3 / 2;
        int t = Math.floorMod((int) (tick * 4) + interval * 19, cycle);
        int stored = Math.min(t / interval, (cycle - t) * 2 / interval);
        var box = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.CHARGE, Math.min(SLOTS, stored));
        c.block(box, .5, -.5, .5, 1);
        c.block(CORNER[Math.clamp(stored - SLOTS, 0, SLOTS)], -.5, -.5, .5, 1);
        c.block(TOP[Math.clamp(stored - 2 * SLOTS, 0, SLOTS)], -.5, .5, .5, 1);
        c.block(FOOT[Math.clamp(stored - 3 * SLOTS, 0, SLOTS)], -.5, -.5, -.5, 1);
    }
}
