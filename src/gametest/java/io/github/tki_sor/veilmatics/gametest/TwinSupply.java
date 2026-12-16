package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.server.GlassPulse;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;

/// Read-only metering at the tee in the two-cell test workshop. Only the
/// three faces on the junction are counted; never add up consecutive pipes.
public final class TwinSupply implements AutoCloseable {
    private final BlockPos tee;
    private final GlassPulse.Subscription meter;
    private int north;
    private int south;
    private int total;
    private int unexpected;

    private TwinSupply(ServerLevel level, BlockPos tee) {
        this.tee = tee.immutable();
        meter = GlassPulse.watch(level, this::read);
    }

    public static TwinSupply track(ServerLevel level, BlockPos tee) {
        return new TwinSupply(level, tee);
    }

    private void read(BlockPos pipe, Direction face, boolean out, int mb, boolean hot) {
        if (!tee.equals(pipe)) return;
        if (hot || mb <= 0) unexpected++;
        else if (face == Direction.WEST && !out) total += mb;
        else if (face == Direction.NORTH && out) north += mb;
        else if (face == Direction.SOUTH && out) south += mb;
        else unexpected++;
    }

    public int northMb() { return north; }
    public int southMb() { return south; }
    public int totalMb() { return total; }
    public int unexpected() { return unexpected; }

    /// Switch the adjacent intake barrel, leaving the cell's open top clear.
    /// On a different build, supply the conductor under the lever explicitly.
    public boolean stopSouth(ServerLevel level, boolean halt) {
        return stopSouth(level, tee.east(2).south(4), halt);
    }

    public boolean stopSouth(ServerLevel level, BlockPos support, boolean halt) {
        var switchPos = support.above();
        var prior = level.getBlockState(switchPos);
        if (!(prior.isAir() || prior.is(Blocks.LEVER))) return false;
        var lever = Blocks.LEVER.defaultBlockState()
                .setValue(LeverBlock.FACE, AttachFace.FLOOR).setValue(LeverBlock.POWERED, halt);
        if (!lever.canSurvive(level, switchPos)) return false;
        level.setBlockAndUpdate(switchPos, lever);
        level.updateNeighborsAt(support, Blocks.LEVER);
        return level.hasNeighborSignal(tee.east(2).south(3)) == halt;
    }

    @Override public void close() { meter.close(); }
}

