package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.server.ProcessBuffer.IDLE;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.JAMMED;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.PAUSED;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.RUNNING;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.UNPOWERED;

import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import io.github.tki_sor.veilmatics.server.FreightGateBlock;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.server.FreightHubBlock;
import io.github.tki_sor.veilmatics.server.FreightHubEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/// Read the same public parcel marking that travels on the tray. Do not
/// look up a destination, retrace a route or expose an order from the HUD.
final class FreightReadouts {
    private FreightReadouts() {}

    static boolean matches(Block block) {
        return block instanceof FreightGateBlock || block instanceof FreightHubBlock;
    }

    private static @Nullable Component part(boolean details, Item item, int count) {
        if (!details || count <= 0 || item == Items.AIR) return null;
        Component name = item.getDefaultInstance().getHoverName();
        return count == 1 ? name : name.copy().append(" × " + count);
    }

    static Row cargo(int mode, String label, DispatchSlip slip, @Nullable Component detail) {
        String tag = switch (slip) {
            case SAMPLE -> "freight.sample";
            case KIT -> "freight.kit";
            case NONE -> label;
        };
        // A physical stoppage takes precedence over the ticket.
        var header = Component.translatable("factory.veilmatics." + (mode == RUNNING ? tag : label));
        if (mode != RUNNING && slip != DispatchSlip.NONE && detail != null)
            detail = Component.translatable("factory.veilmatics." + tag).append("  ").append(detail);
        return new Row(mode, header, detail, FactoryInspection.Detail.CARGO);
    }

    static @Nullable Row read(@Nullable BlockEntity unit, boolean details) {
        if (unit instanceof FreightHubEntity hub) {
            var content = part(details, hub.article(), hub.pieces());
            if (hub.paused()) return cargo(PAUSED, "pause", hub.slip(), content);
            if (hub.powerless()) return cargo(UNPOWERED, "power", hub.slip(), content);
            if (hub.disconnected()) return cargo(JAMMED, "freight.joint", hub.slip(), content);
            if (hub.blocked()) return cargo(JAMMED, "freight.wait", hub.slip(), content);
            return hub.pieces() == 0 ? cargo(IDLE, "hold", DispatchSlip.NONE, null)
                    : cargo(RUNNING, "active", hub.slip(), content);
        }
        if (!(unit instanceof FreightGateEntity gate)) return null;
        var content = part(details, gate.article(), gate.pieces());
        var level = gate.getLevel();
        if (level != null && ChunkView.loaded(level, gate.getBlockPos(), 2)
                && level.hasNeighborSignal(gate.getBlockPos())) return cargo(PAUSED, "pause", gate.slip(), content);
        if (gate.blocked()) return cargo(JAMMED, "awaiting_pickup", gate.slip(), content);
        if (gate.pieces() > 0) return cargo(RUNNING, "active", gate.slip(), content);
        return gate.sample() == Items.AIR ? cargo(IDLE, "hold", DispatchSlip.NONE, null)
                : new Row(IDLE, Component.translatable("status.veilmatics.freight_gate.filter",
                        gate.sample().getDefaultInstance().getHoverName()), null);
    }
}
