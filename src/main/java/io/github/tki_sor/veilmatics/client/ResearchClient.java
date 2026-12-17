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
        event.register(ResearchNetwork.Snapshot.TYPE, (packet, context) -> {
            var next = packet.view();
            StudyMarks.refresh(next);
            ResearchDispatch.receive(current, next);
            current = next;
        });
        event.register(ResearchNetwork.Reading.TYPE, (packet, context) -> {
            var next = current.update(packet.revision(), packet.meter(), packet.totals());
            if (next != current && !packet.totals().isEmpty()) StudyMarks.refresh(next);
            current = next;
        });
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        current = ResearchView.EMPTY;
        StudyMarks.clear();
        ResearchDispatch.clear();
    }

    public static ResearchView view() { return current; }
    public static boolean start(String id) { return send(Action.START, id); }
    public static boolean pause() { return send(Action.PAUSE, ""); }
    public static boolean resume() { return send(Action.RESUME, ""); }
    public static boolean enqueue(String id) { return send(Action.ENQUEUE, id); }
    public static boolean remove(String id) { return send(Action.REMOVE, id); }
    public static boolean plan(String id) { return send(Action.PLAN, id); }
    public static boolean earlier(String id) { return send(Action.EARLIER, id); }
    public static boolean later(String id) { return send(Action.LATER, id); }
    public static boolean prioritize(String id, int direction, long revision) {
        return current.revision() == revision && send(direction < 0 ? Action.PROMOTE : Action.DEFER, id);
    }
    public static boolean clearQueue() { return send(Action.CLEAR, ""); }

    private static boolean send(Action action, String id) {
        if (Minecraft.getInstance().getConnection() == null) return false;
        ClientPacketDistributor.sendToServer(new ResearchNetwork.Selection(current.revision(), action.ordinal(), id));
        return true;
    }
}
