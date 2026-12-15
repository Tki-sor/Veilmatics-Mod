package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

/// Local tachometer: one short strip chart is shared by viewers of this one belt.
/// No inventory, position reference to another block, or production forecast is sent.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class BeltReadout {
    private BeltReadout() {}

    public record Probe(BlockPos pos, int ticket) implements CustomPacketPayload {
        private static final Type<Probe> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "belt_probe"));
        @Override public Type<Probe> type() { return TYPE; }
    }

    public record Pulse(BlockPos pos, int ticket, int samples, int spans) implements CustomPacketPayload {
        public static final Type<Pulse> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "belt_pulse"));
        @Override public Type<Pulse> type() { return TYPE; }
    }

    private static final Map<ServerPlayer, Integer> LAST_PROBE = new WeakHashMap<>();

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Probe.TYPE, StreamCodec.composite(BlockPos.STREAM_CODEC, Probe::pos,
                        ByteBufCodecs.VAR_INT, Probe::ticket, Probe::new), BeltReadout::receive)
                .playToClient(Pulse.TYPE, StreamCodec.composite(BlockPos.STREAM_CODEC, Pulse::pos,
                        ByteBufCodecs.VAR_INT, Pulse::ticket, ByteBufCodecs.INT, Pulse::samples,
                        ByteBufCodecs.VAR_INT, Pulse::spans, Pulse::new));
    }

    private static void receive(Probe probe, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        int now = player.tickCount;
        Integer previous = LAST_PROBE.get(player);
        if (previous != null && now - previous >= 0 && now - previous < 5) return;
        LAST_PROBE.put(player, now);
        var response = read(player, probe);
        if (response != null) context.reply(response);
    }

    static @Nullable Pulse read(ServerPlayer player, Probe probe) {
        if (!WorkshopReach.active(player) || player.containerMenu != player.inventoryMenu || player.isSleeping()
                || !player.isHolding(ContentRegistry.POWER_PROBE.get())) return null;
        var level = player.level();
        var pos = probe.pos;
        if (!MachinePorts.permitted(player, level, pos) || !(level.getBlockState(pos).getBlock() instanceof TransportBlock)
                || !PortReadout.allowedSight(player, pos)
                || !(TransportBlockEntity.present(level, pos) instanceof TransportBlockEntity belt)) return null;
        var pulse = belt.inspectPulse(level.getGameTime());
        return new Pulse(pos, probe.ticket, pulse.samples(), pulse.spans());
    }
}
