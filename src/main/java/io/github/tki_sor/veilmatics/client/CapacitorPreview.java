package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.CapacitorBankBlock;
import io.github.tki_sor.veilmatics.server.CapacitorTapBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.simulation.CapacitorRun;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CAPACITOR_BANK;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CAPACITOR_TAP;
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

    /// Unfold the stack into the bench's four-column sheet. The upper
    /// leaf draws first at the local tap, the foot feeds the box first.
    private static final int FOLD = 1 | 1 << 4 | 1 << 5;
    private static final CapacitorRun SINGLE = new CapacitorRun(FOLD, -1, Electrical.DISCHARGE_W);
    private static final CapacitorRun PAIRED = new CapacitorRun(FOLD, 0, Electrical.DISCHARGE_W);

    static void draw(Canvas c, float tick, boolean tapped) {
        var run = tapped ? PAIRED : SINGLE;
        int step = Electrical.STORAGE_STEP_J;
        int cycle = run.seconds * 2;
        int beat = Math.floorMod((int) (tick * .4) + (tapped ? cycle - 19 : 38), cycle) - run.fillSeconds * 2;
        var box = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.CHARGE, run.boxJ(beat) / step);
        double x = tapped ? 0 : -.5;
        c.block(box, x + 1, -.5, .5, 1);
        c.block(CORNER[run.bankJ(4, beat) / step], x, -.5, .5, 1);
        c.block(TOP[run.bankJ(0, beat) / step], x, .5, .5, 1);
        c.block(FOOT[run.bankJ(5, beat) / step], x, -.5, -.5, 1);
        if (tapped) {
            var lug = CAPACITOR_TAP.get().defaultBlockState().setValue(CapacitorTapBlock.FACING, EAST)
                    .setValue(CapacitorTapBlock.LIT, run.feeding(beat));
            c.block(lug, x - 1, .5, .5, 1);
        }
    }
}
