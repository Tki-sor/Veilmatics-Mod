package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.server.ProcessBuffer.IDLE;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.JAMMED;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.NO_STOCK;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.PAUSED;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.RUNNING;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.UNPOWERED;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.BandingBlock;
import io.github.tki_sor.veilmatics.server.BandingEntity;
import io.github.tki_sor.veilmatics.server.DispatchTableBlock;
import io.github.tki_sor.veilmatics.server.DispatchTableEntity;
import io.github.tki_sor.veilmatics.server.PickingBenchBlock;
import io.github.tki_sor.veilmatics.server.PickingEntity;
import io.github.tki_sor.veilmatics.server.StockGateBlock;
import io.github.tki_sor.veilmatics.server.StockGateEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/// Read the counters, samples and lamps already sent to the renderer, never
/// the submitted order, a full stack or the contents of a nearby warehouse.
final class OrderReadouts {
    private OrderReadouts() {}

    static boolean matches(Block block) {
        return block instanceof DispatchTableBlock || block instanceof PickingBenchBlock
                || block instanceof BandingBlock || block instanceof StockGateBlock;
    }

    static @Nullable Row read(@Nullable BlockEntity unit, boolean details) {
        return switch (unit) {
            case DispatchTableEntity table -> dispatch(table, details);
            case PickingEntity bench -> picking(bench, details);
            case BandingEntity bander -> parcel(bander, details);
            case StockGateEntity gate -> gate(gate, details);
            case null, default -> null;
        };
    }

    private static Component label(String id, Object... args) {
        return Component.translatable("factory.veilmatics." + id, args);
    }

    private static Component name(Item item) {
        return item.getDefaultInstance().getHoverName();
    }

    /// All three workstations also take shaft power. A stalled motor
    /// isn't evidence of a broken wire.
    private static Row stalled(@Nullable Component extra) {
        return new Row(UNPOWERED, label("order.drive"), extra);
    }

    private static Row dispatch(DispatchTableEntity table, boolean details) {
        var count = details && table.dialGoal() > 0
                ? label("order.filled", table.dialFilled(), table.dialGoal()) : null;
        return switch (table.phase()) {
            case EMPTY -> new Row(IDLE, label("die_empty"), null);
            case SEEK -> new Row(IDLE, label("order.seeking"), null);
            case WORK -> new Row(RUNNING, label("order.loading"), count);
            case SHORT -> new Row(NO_STOCK, table.sample() == Items.AIR ? label("feed")
                    : label("awaiting_sample", name(table.sample())), count);
            case FULL -> new Row(JAMMED, label("order.no_room"), count);
            // The 0/goal reset when the crate goes offline is not a measurement.
            case OFFLINE -> new Row(JAMMED, label("order.disconnected"), null);
            case POWER -> stalled(count);
            case PAUSED -> new Row(PAUSED, label("pause"), count);
            case READY -> new Row(IDLE, label("die_ready"), count);
        };
    }

    private static Row picking(PickingEntity bench, boolean details) {
        var target = details && bench.total() > 0 && bench.target() != Items.AIR
                ? label("order.target", name(bench.target()), bench.total()) : null;
        return switch (bench.phase()) {
            case BLANK -> new Row(IDLE, label("order.unset"), null);
            case MISMATCH -> new Row(NO_STOCK, label("order.mismatch"), null);
            // Bits identify unfilled ingredient slots, not a count of items.
            // A missing slot's icon may be just one of several alternatives.
            case SHORT -> new Row(NO_STOCK, label("order.slots", Integer.bitCount(bench.missing())), target);
            case POWER -> stalled(target);
            case PLANNED -> new Row(IDLE, label("order.matched"), target);
            case READY -> new Row(IDLE, label("die_ready"), target);
        };
    }

    private static Row parcel(BandingEntity bander, boolean details) {
        var item = bander.material();
        var sample = bander.sample();
        Component goods = null;
        if (details && item != Items.AIR && bander.quantity() > 0) {
            goods = bander.signal() == BandingEntity.State.GATHERING
                    ? label("order.batch", name(item), bander.quantity(), bander.lot())
                    : label("order.contents", name(item), bander.quantity());
        } else if (details && sample != Items.AIR) {
            goods = label("order.target", name(sample), bander.lot());
        }
        return switch (bander.signal()) {
            case IDLE -> new Row(IDLE, label("feed"), goods);
            case GATHERING -> new Row(IDLE, label("order.gather"), goods);
            case UNPOWERED -> stalled(goods);
            case CLAMP -> new Row(RUNNING, label(bander.pallet() == ContentRegistry.PARCEL.get()
                    ? "order.opening" : "order.packing"), goods);
            case READY -> new Row(IDLE, label("awaiting_pickup"), goods);
            case BLOCKED -> new Row(JAMMED, label("full"), goods);
            case PAUSED -> new Row(PAUSED, label("pause"), goods);
        };
    }

    private static Row gate(StockGateEntity gate, boolean details) {
        var quota = details && gate.sample() != Items.AIR
                ? label("order.reserve", name(gate.sample()), gate.dialReserve(), gate.lot()) : null;
        return switch (gate.phase()) {
            case BLANK -> new Row(IDLE, label("order.unset"), null);
            case UNLINKED -> new Row(NO_STOCK, label("die_rack"), quota);
            case LOW -> new Row(NO_STOCK, label("order.low"), quota);
            case FILLING -> new Row(IDLE, label("order.gather"), quota);
            // READY is a release permission, not evidence that an item moved.
            case READY -> new Row(IDLE, label("order.release", gate.pending() > 0 ? gate.pending() : gate.lot()), quota);
            case PAUSED -> new Row(PAUSED, label("pause"), quota);
        };
    }
}
