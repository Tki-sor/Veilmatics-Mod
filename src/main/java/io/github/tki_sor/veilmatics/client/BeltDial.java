package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BeltReadout;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.DeliveryPulse;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// Count delivered items, not attempts, belt slots or the speed of the texture.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BeltDial {
    private static WeakReference<ClientLevel> owner = new WeakReference<>(null);
    private static @Nullable BlockPos target;
    private static @Nullable Component label;
    private static int ticket, dwell, samples, readAt, requestAt = -100;

    private BeltDial() {}

    @SubscribeEvent
    static void network(RegisterClientPayloadHandlersEvent event) {
        event.register(BeltReadout.Pulse.TYPE, (msg, ctx) -> {
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.level != owner.get() || ticket != msg.ticket()
                    || !msg.pos().equals(target) || msg.spans() < 0 || msg.spans() > DeliveryPulse.WIDTH) return;
            readAt = mc.player.tickCount;
            samples = msg.samples();
            label = msg.spans() == 0 ? null : Component.translatable("meter.veilmatics.belt_pulse",
                    DeliveryPulse.total(samples), EngineeringUnits.duration(Electrical.seconds(msg.spans() * DeliveryPulse.SPAN)));
        });
    }

    @SubscribeEvent
    static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        ConveyorLens.release();
        owner.clear();
        target = null;
        label = null;
        requestAt = -100;
        ++ticket;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        if (level != owner.get()) {
            ConveyorLens.release();
            owner = new WeakReference<>(level);
            requestAt = -100;
            target = null;
            label = null;
            ++ticket;
        }
        boolean holding = player != null && player.isHolding(ContentRegistry.POWER_PROBE.get());
        if (level == null || !holding || !WorkshopDock.visible()) {
            // The geometric lens also works outside the 2.5D camera.
            if (!holding || mc.gui.hud.isHidden() || mc.gui.screen() != null) ConveyorLens.release();
            target = null;
            label = null;
            return;
        }
        var pos = PowerLineOverlay.target(mc);
        if (pos == null || pos.getY() > WorkshopCutaway.ceiling() || !ChunkView.loaded(level, pos)
                || !player.isWithinBlockInteractionRange(pos, 0)
                || !(level.getBlockState(pos).getBlock() instanceof TransportBlock)) {
            target = null;
            label = null;
            return;
        }
        if (!pos.equals(target)) {
            target = pos.immutable();
            label = null;
            ++ticket;
            dwell = 0;
        }
        int now = player.tickCount;
        if (now < readAt || now - readAt > DeliveryPulse.LEASE) label = null;
        if (dwell < 4 && ++dwell < 4 && WorkshopTarget.blockPosition(mc) == null) return;
        if (now >= requestAt && now - requestAt < DeliveryPulse.SPAN) return;
        requestAt = now;
        ClientPacketDistributor.sendToServer(new BeltReadout.Probe(pos, ticket));
    }

    static boolean submit(GuiGraphicsExtractor g, BlockPos selected, PlantProjection.Point point, int color) {
        if (label == null || !selected.equals(target) || owner.get() != Minecraft.getInstance().level) return false;
        FactoryLabels.submitMeter(g, point.x(), point.y(), color, label, 23, samples);
        return true;
    }
}
