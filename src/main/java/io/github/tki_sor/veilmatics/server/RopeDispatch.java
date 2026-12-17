package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// An address carried by a real basket or transfer tray. The entire note
/// moves with the same stack, including its original research deadline.
/// Ordinary freight has no warehouse claim; it may simply be on its way
/// to a laboratory already served by the loaded hub.
final class RopeDispatch {
    private static final String RELAY = "relay_terminal";
    // Two independent cables, one transfer table and a graded spur on
    // the far side of the terminal's longest legal gallery.
    static final int REACH = 2 * (RopeSpan.MAX_RUN + RopeSpan.MAX_RISE + 2 * RopeSpan.MAX_MAST)
            + 28 + 2 * DemandFeederEntity.REACH;

    private final SampleDispatch.Shipment samples = new SampleDispatch.Shipment();
    private final @Nullable AssemblyTransit stock;
    private final @Nullable BlockPos terminal;
    private final boolean requested;

    private RopeDispatch(boolean requested, @Nullable AssemblyTransit stock, @Nullable BlockPos terminal) {
        this.requested = requested;
        this.stock = stock;
        this.terminal = terminal;
    }

    static @Nullable RopeDispatch call(ServerLevel level, BlockPos at, ItemStack load,
                                      FreightDispatcherEntity.Order order, FreightHubEntity hub, boolean relay) {
        var ticket = order.bay() == null ? null : AssemblyTransit.send(level, at, load, order.bay(), false);
        if (ticket == null && order.bay() != null) return null;
        var note = new RopeDispatch(true, ticket, relay ? hub.getBlockPos().immutable() : null);
        if (ticket == null) note.samples.book(level, order.lab(), load);
        return note;
    }

    static @Nullable RopeDispatch regular(ServerLevel level, @Nullable SampleIntake target, ItemStack load) {
        if (target == null) return null;
        var note = new RopeDispatch(false, null, null);
        note.samples.book(level, target, load);
        return note;
    }

    boolean requested() { return requested; }

    boolean via(@Nullable FreightHubEntity hub) {
        return terminal != null && hub != null && terminal.equals(hub.getBlockPos());
    }

    FreightHubEntity.@Nullable Offer offer(ServerLevel level, FreightHubEntity hub, ItemStack load) {
        if (terminal != null && !via(hub)) return null;
        var destination = stock == null ? null : stock.destination(load);
        if (stock != null && destination == null) return null;
        return hub.offer(level, load, requested && stock == null,
                requested ? samples.destination(level, load) : null, destination);
    }

    void resume(ServerLevel level, BlockPos pos) {
        if (stock == null) samples.resume(level, pos);
        else stock.resume(level);
    }

    void suspend(ServerLevel level) {
        if (stock == null) samples.suspend(level);
        else stock.release(level);
    }

    /// The terminal takes over a kit intact. Research, unlike a kit,
    /// renews its forecast only when the terminal physically accepts it.
    @Nullable AssemblyTransit deliver(ServerLevel level) {
        samples.clear(level);
        return stock;
    }

    void save(ValueOutput out, ItemStack load) {
        if (load.isEmpty()) return;
        if (stock != null) stock.save(out, load);
        else samples.save(out);
        if (requested) out.putBoolean("requested", true);
        if (terminal != null) out.store(RELAY, BlockPos.CODEC, terminal);
    }

    static @Nullable RopeDispatch read(ValueInput in, BlockPos pos, ItemStack load) {
        if (load.isEmpty()) return null;
        var stock = AssemblyTransit.read(in, pos, load);
        var terminal = in.read(RELAY, BlockPos.CODEC).orElse(null);
        var requested = stock != null || terminal != null || in.getBooleanOr("requested", false);
        var note = new RopeDispatch(requested, stock, terminal);
        if (stock == null) note.samples.load(in, load);
        return requested || note.samples.stamped(load) ? note : null;
    }

    static void conceal(CompoundTag tag) {
        tag.remove("sample_target");
        tag.remove("sample_departed");
        tag.remove(AssemblyTransit.KEY);
        tag.remove(AssemblyTransit.LAST);
        tag.remove("requested");
        tag.remove(RELAY);
    }

    void stamp(CompoundTag packet, ItemStack load) {
        DispatchSlip.stamp(packet, samples.stamped(load), stock != null && stock.carries(load));
    }
}
