package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/// The hover diagram only needs six-face assignments. A probe cannot read
/// inventories, force a chunk load, rotate a machine, or write a port.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PortReadout {
    private PortReadout() {}

    public record Probe(BlockPos pos, int ticket, int machine, boolean open) implements CustomPacketPayload {
        private static final Type<Probe> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "port_probe"));
        @Override public Type<Probe> type() { return TYPE; }
    }

    public record Wiring(BlockPos pos, int ticket, int machine, long overrides) implements CustomPacketPayload {
        public static final Type<Wiring> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "port_wiring"));
        @Override public Type<Wiring> type() { return TYPE; }
    }

    private static final Map<ServerPlayer, Integer> LAST_PROBE = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> LAST_OPEN = new WeakHashMap<>();

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Probe.TYPE, StreamCodec.composite(BlockPos.STREAM_CODEC, Probe::pos,
                        ByteBufCodecs.VAR_INT, Probe::ticket, ByteBufCodecs.VAR_INT, Probe::machine,
                        ByteBufCodecs.BOOL, Probe::open, Probe::new),
                        PortReadout::receive)
                .playToClient(Wiring.TYPE, StreamCodec.composite(BlockPos.STREAM_CODEC, Wiring::pos,
                        ByteBufCodecs.VAR_INT, Wiring::ticket, ByteBufCodecs.VAR_INT, Wiring::machine,
                        ByteBufCodecs.VAR_LONG, Wiring::overrides, Wiring::new));
    }

    private static void receive(Probe probe, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !WorkshopReach.active(player)
                || player.containerMenu != player.inventoryMenu || player.isSleeping()) return;
        int now = player.tickCount;
        var throttle = probe.open ? LAST_OPEN : LAST_PROBE;
        Integer previous = throttle.get(player);
        if (previous != null && now - previous >= 0 && now - previous < 3) return;
        throttle.put(player, now);
        var level = player.level();
        BlockPos pos = probe.pos;
        if (!MachinePorts.permitted(player, level, pos)) return;
        var state = level.getBlockState(pos);
        var type = PortStencil.of(state);
        if (type == null || probe.machine != type.ordinal()) return;
        Vec3 eye = player.getEyePosition(), center = Vec3.atCenterOf(pos);
        // Check that even the short visibility test stays entirely in loaded terrain.
        BlockPos here = BlockPos.containing(eye);
        if (!level.hasChunksAt(Math.min(here.getX(), pos.getX()), Math.min(here.getY(), pos.getY()),
                Math.min(here.getZ(), pos.getZ()), Math.max(here.getX(), pos.getX()), Math.max(here.getY(), pos.getY()),
                Math.max(here.getZ(), pos.getZ()))) return;
        var hit = level.clip(new ClipContext(eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(pos)) return;
        if (probe.open()) {
            MachinePortsMenu.open(player, pos);
            return;
        }
        long mask = MachinePorts.resolve(level, pos, state).overrides();
        context.reply(new Wiring(pos, probe.ticket, type.ordinal(), mask));
    }
}
