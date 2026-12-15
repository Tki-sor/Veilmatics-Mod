package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// A short-lived view of attached machine tanks. No item exchange, capacity or fluid stock of its own.
record PipeTap(ServerLevel level, BlockPos pos, @Nullable Direction face) implements ResourceHandler<FluidResource> {
    private @Nullable FluidLine route(int slot) {
        if (slot != 0) return null;
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof FluidPipeBlock)
                || face != null && !state.getValue(FluidPipeBlock.JOINT).passes(face)) return null;
        var line = FluidLine.fromPipe(level, pos);
        return line.capacity() == 0 ? null : line;
    }
    @Override public int size() { return 1; }
    @Override public FluidResource getResource(int slot) {
        var line = route(slot);
        return line == null || line.available() == 0 ? FluidResource.EMPTY : line.medium();
    }
    @Override public long getAmountAsLong(int slot) {
        var line = route(slot);
        return line == null ? 0 : line.available();
    }
    @Override public long getCapacityAsLong(int slot, FluidResource resource) {
        var line = route(slot);
        return line == null || !resource.isEmpty() && !line.medium().equals(resource) ? 0 : line.room() + line.available();
    }
    @Override public boolean isValid(int slot, FluidResource fluid) {
        var line = route(slot);
        return line != null && (fluid.isEmpty() || line.medium().equals(fluid));
    }
    @Override public int insert(int slot, FluidResource resource, int amount, TransactionContext tx) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        var line = route(slot);
        return line == null || !line.medium().equals(resource) ? 0 : line.supply(amount, tx);
    }
    @Override public int extract(int slot, FluidResource resource, int amount, TransactionContext tx) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        var line = route(slot);
        return line == null || !line.medium().equals(resource) ? 0 : line.draw(amount, tx);
    }
}
