package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Link;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class GridObservers {
    private static final Map<ServerLevel, ArrayList<Observer>> ACTIVE = new WeakHashMap<>();

    private GridObservers() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(PowerSweep.TYPE, PowerSweep.CODEC);
    }

    private static final class Observer {
        final UUID player;
        final CircuitTrace.Batch batch = new CircuitTrace.Batch();
        BlockPos centre;
        ChunkTrackingView chunks;
        boolean wasVisible;
        long tick;

        Observer(ServerPlayer player, long tick) {
            this.player = player.getUUID();
            begin(player, tick);
        }

        private void begin(ServerPlayer target, long tick) {
            this.tick = tick;
            centre = target.blockPosition().immutable();
            chunks = target.getChunkTrackingView();
            batch.clear();
        }

        private void flush(ServerPlayer target, long now) {
            if ((wasVisible || batch.size() > 0) && centre.closerThan(target.blockPosition(), 10)
                    && target.getChunkTrackingView().equals(chunks)) {
                PacketDistributor.sendToPlayer(target, new PowerSweep(centre, batch.snapshot()));
                wasVisible = batch.size() > 0;
            }
            begin(target, now);
        }

        private void add(BlockPos from, BlockPos to, int amount) {
            int x = from.getX() - centre.getX();
            int y = from.getY() - centre.getY();
            int z = from.getZ() - centre.getZ();
            if (Math.abs(x) > CircuitTrace.RADIUS || Math.abs(z) > CircuitTrace.RADIUS || y < -16 || y > 15
                    || !chunks.contains(from.getX() >> 4, from.getZ() >> 4)
                    || !chunks.contains(to.getX() >> 4, to.getZ() >> 4)) return;
            Direction toward = Direction.getNearest(to.getX() - from.getX(), to.getY() - from.getY(),
                    to.getZ() - from.getZ(), null);
            if (toward != null) batch.add(CircuitTrace.pack(x, y, z, toward.ordinal(), amount));
        }
    }

    @SubscribeEvent
    public static void observe(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % PowerWindow.TICKS != 0) return;
        var viewers = ACTIVE.get(level);
        for (var player : level.players()) {
            if (!player.isAlive() || !player.isHolding(ContentRegistry.POWER_PROBE.get())) continue;
            if (viewers == null) ACTIVE.put(level, viewers = new ArrayList<>());
            Observer present = null;
            for (int i = 0; i < viewers.size(); i++) {
                if (viewers.get(i).player.equals(player.getUUID())) {
                    present = viewers.get(i);
                    break;
                }
            }
            if (present == null) viewers.add(new Observer(player, now));
            else present.flush(player, now);
        }
        if (viewers != null) {
            viewers.removeIf(observer -> observer.tick != now);
            if (viewers.isEmpty()) ACTIVE.remove(level);
        }
    }

    static void paid(ServerLevel level, BlockPos source, Link tail, int joules) {
        if (joules <= 0) return;
        var viewers = ACTIVE.get(level);
        if (viewers == null) return;
        BlockPos previous = source;
        for (var step = tail; step != null; step = step.previous()) {
            for (int i = 0; i < viewers.size(); i++) viewers.get(i).add(previous, step.pos(), joules);
            previous = step.pos();
        }
    }

    static void shortfall(ServerLevel level, BlockPos load, int missingJ) {
        var viewers = ACTIVE.get(level);
        if (viewers == null) return;
        for (int i = 0; i < viewers.size(); i++) {
            var viewer = viewers.get(i);
            if (!viewer.chunks.contains(load.getX() >> 4, load.getZ() >> 4)) continue;
            int sample = CircuitTrace.deficit(load.getX() - viewer.centre.getX(),
                    load.getY() - viewer.centre.getY(), load.getZ() - viewer.centre.getZ(), missingJ);
            viewer.batch.add(sample);
        }
    }
}
