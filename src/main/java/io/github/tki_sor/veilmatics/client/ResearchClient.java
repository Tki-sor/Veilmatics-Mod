package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.server.ResearchNetwork;
import io.github.tki_sor.veilmatics.server.ResearchNetwork.Action;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/// The client can select work. It never grants a technology or reports an amount.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ResearchClient {
    private ResearchClient() {}
    private static ResearchView current = ResearchView.EMPTY;

    @SubscribeEvent public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(ResearchNetwork.Open.TYPE, (packet, context) -> {
            if (Minecraft.getInstance().gui.screen() == null) TechnologyScreen.open(null, packet.project());
        });
        event.register(ResearchNetwork.Snapshot.TYPE, (packet, context) -> current = packet.view());
        event.register(ResearchNetwork.Reading.TYPE, (packet, context) -> {
            if (packet.revision() == current.revision())
                current = new ResearchView(current.revision(), current.book(), packet.meter());
        });
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        current = ResearchView.EMPTY;
    }

    public static ResearchView view() { return current; }
    public static boolean start(String id) { return send(Action.START, id); }
    public static boolean pause() { return send(Action.PAUSE, ""); }
    public static boolean resume() { return send(Action.RESUME, ""); }
    public static boolean enqueue(String id) { return send(Action.ENQUEUE, id); }
    public static boolean remove(String id) { return send(Action.REMOVE, id); }
    public static boolean plan(String id) { return send(Action.PLAN, id); }
    public static boolean clearQueue() { return send(Action.CLEAR, ""); }

    private static boolean send(Action action, String id) {
        if (Minecraft.getInstance().getConnection() == null) return false;
        ClientPacketDistributor.sendToServer(new ResearchNetwork.Selection(current.revision(), action.ordinal(), id));
        return true;
    }
}
