package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.server.ProcessBuffer.IDLE;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.JAMMED;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.PAUSED;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.RUNNING;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.UNPOWERED;

import io.github.tki_sor.veilmatics.client.FactoryInspection.Detail;
import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.BridgeCraneEntity;
import io.github.tki_sor.veilmatics.server.RopeLoaderEntity;
import io.github.tki_sor.veilmatics.server.RopeTurnEntity;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.server.StackerEntity;
import io.github.tki_sor.veilmatics.server.WeighPanEntity;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/// Read the target's own indicators. A station can describe its own basket
/// and a line-wide interlock, not the opposite basket or the depot stock.
final class LiftReadouts {
    private LiftReadouts() {}

    static @Nullable Row read(@Nullable BlockEntity machine, boolean details) {
        return switch (machine) {
            case BridgeCraneEntity hoist -> crane(hoist, details);
            case RopewayStationEntity end -> station(end, details);
            case StackerEntity stacker -> stacker(stacker, details);
            case RopeLoaderEntity loader -> deck(loader.unloading() ? "on_exit" : "on_deck",
                    loader.displayed(), loader.article(), details);
            case RopeTurnEntity turn -> deck("transfer", turn.displayed(), turn.article(), details);
            case WeighPanEntity pan -> gauge(pan, details);
            case null, default -> null;
        };
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("factory.veilmatics.lift." + key, args);
    }

    private static Component article(Item item) {
        return item.getDefaultInstance().getHoverName();
    }

    private static @Nullable Component goods(ItemStack stack, String key) {
        if (stack.isEmpty()) return null;
        return text(key, article(stack.getItem()), stack.getCount());
    }

    private static Row crane(BridgeCraneEntity crane, boolean details) {
        int mode = switch (crane.status()) {
            case READY, EMPTY, OFFLINE, STOCKED, WHOLE_LOT -> IDLE;
            case MOVING -> RUNNING;
            case STOPPED, STATION_HELD -> PAUSED;
            case WAIT_POWER -> UNPOWERED;
            default -> JAMMED;
        };
        // A station may be on a lower level, and a trolley may be seeking
        // cargo at an intermediate stop. Do not assume a two-block drop.
        var phase = switch (crane.status()) {
            case MOVING -> switch (crane.travel().phase()) {
                case RELEASE, SEEK, DESCEND -> text("approach");
                case OPEN, BACK, ABORT, PARK -> text("return");
                default -> crane.status().label();
            };
            case NO_SOURCE -> text("no_pickup");
            case NO_DESTINATION -> text("no_drop");
            case FULL -> text("full");
            case NO_RAIL -> text("rail");
            case CONFLICT -> text("conflict");
            case DETACHED -> text("span");
            case OBSTACLE -> text("below");
            case STOCKED -> text("stocked");
            case STATION_CHANGED -> text("changed");
            case WHOLE_LOT -> text("whole");
            default -> crane.status().label();
        };
        return new Row(mode, phase, details ? goods(crane.cargo(), "cargo") : null, Detail.CARGO);
    }

    private static Row station(RopewayStationEntity end, boolean details) {
        int mode = switch (end.state()) {
            case OPEN, READY, EMPTY, ASLEEP, ARRIVED -> IDLE;
            case MOVING -> RUNNING;
            case POWER -> UNPOWERED;
            case BRAKED -> PAUSED;
            case NO_BAY, BLOCKED, BROKEN, FULL, MAST -> JAMMED;
        };
        var phase = switch (end.state()) {
            case OPEN -> text("open");
            case NO_BAY -> text("bay");
            case MAST -> text("mast");
            case BROKEN -> text("broken");
            default -> Component.translatable("status.veilmatics.ropeway."
                    + end.state().name().toLowerCase(Locale.ROOT));
        };
        if (!details) return new Row(mode, phase, null);
        var cargo = goods(end.cargo(), "basket");
        if (cargo != null) return new Row(mode, phase, cargo, Detail.CARGO);
        var span = end.span();
        return new Row(mode, phase, span == null ? null : text(end.drive() ? "drive" : "idler", span.run()));
    }

    private static Row stacker(StackerEntity tower, boolean details) {
        String key = "status.veilmatics.stacker.";
        int mode = switch (tower.signal()) {
            case IDLE, EMPTY, READY -> IDLE;
            case MOVING -> RUNNING;
            case UNPOWERED -> UNPOWERED;
            case PAUSED -> PAUSED;
            case NO_RACK, FULL -> JAMMED;
        };
        var phase = switch (tower.signal()) {
            case NO_RACK -> Component.translatable(key + "missing");
            case MOVING -> text("moving");
            case UNPOWERED -> BridgeCraneEntity.Status.WAIT_POWER.label();
            case READY -> text("output");
            case FULL -> text("rack");
            default -> Component.translatable(key + tower.signal().name().toLowerCase(Locale.ROOT));
        };
        if (!details) return new Row(mode, phase, null);
        // Signal and displayed article are synchronized; the actual job,
        // travel credit and how many items are in the crate are not.
        Item item = switch (tower.signal()) {
            case READY -> tower.outgoing();
            case FULL -> tower.incoming();
            default -> tower.lifted();
        };
        return new Row(mode, phase, item == Items.AIR ? null : article(item), Detail.CARGO);
    }

    private static Row deck(String key, int count, Item item, boolean details) {
        if (count <= 0) return new Row(IDLE, text("vacant"), null);
        return new Row(IDLE, text(key, count), details && item != Items.AIR ? article(item) : null, Detail.CARGO);
    }

    private static Row gauge(WeighPanEntity pan, boolean details) {
        // The end stop may be lowered with a load still on the scale.
        // Never clamp the observed load or imply an item has vanished.
        String status = pan.count() == 0 ? "vacant" : pan.count() >= pan.span() ? "stop" : "weighing";
        Component reading = null;
        if (details) {
            reading = pan.setting() == pan.span() ? text("scale", pan.count(), pan.span())
                    : text("capped", pan.count(), pan.span(), pan.setting());
        }
        return new Row(IDLE, text(status), reading);
    }
}
