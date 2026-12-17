package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Link;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.FlowReadings;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.ArrayList;
import java.util.Arrays;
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
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class GridObservers {
    private static final Direction[] FACES = Direction.values();
    private static final Map<ServerLevel, ArrayList<Observer>> ACTIVE = new WeakHashMap<>();

    private GridObservers() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(PowerSweep.TYPE, PowerSweep.CODEC);
        event.registrar("1").playToClient(SupplyAudit.TYPE, SupplyAudit.CODEC);
        event.registrar("3").playToClient(WaterSweep.TYPE, WaterSweep.CODEC);
    }

    static int footprint(BlockPos centre, ChunkTrackingView view) {
        int mask = 0;
        for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            if (view.contains((centre.getX() >> 4) + dx, (centre.getZ() >> 4) + dz))
                mask |= FlowReadings.Coverage.bit(dx, dz);
        }
        return mask;
    }

    /// Only spans still visible at both ends may leave the server when the view changes.
    /// Metered taps and electrical deficits only have one endpoint. All coordinates remain
    /// relative to the observer's original position for this half-second.
    static boolean inView(BlockPos centre, int tracked, int address) {
        int x = (centre.getX() & 15) + CircuitTrace.dx(address);
        int z = (centre.getZ() & 15) + CircuitTrace.dz(address);
        if ((tracked & FlowReadings.Coverage.bit(x >> 4, z >> 4)) == 0) return false;
        if (CircuitTrace.direction(address) >= FACES.length) return true;
        var face = FACES[CircuitTrace.direction(address)];
        return (tracked & FlowReadings.Coverage.bit((x + face.getStepX()) >> 4, (z + face.getStepZ()) >> 4)) != 0;
    }

    private static final class Observer {
        final UUID player;
        final CircuitTrace.Batch batch = new CircuitTrace.Batch();
        final FlowReadings.Batch water = new FlowReadings.Batch();
        BlockPos centre;
        ChunkTrackingView chunks;
        boolean wasVisible;
        private int tracked;
        long tick;

        Observer(ServerPlayer player, long tick) {
            this.player = player.getUUID();
            begin(player, tick);
        }

        private void begin(ServerPlayer target, long tick) {
            this.tick = tick;
            var pos = target.blockPosition();
            var view = target.getChunkTrackingView();
            if (centre == null || (centre.getX() >> 4) != (pos.getX() >> 4)
                    || (centre.getZ() >> 4) != (pos.getZ() >> 4) || !view.equals(chunks)) {
                tracked = footprint(pos, view);
            }
            centre = pos.immutable();
            chunks = view;
            batch.clear();
            water.clear(centre.getX(), centre.getZ());
        }

        private void flush(ServerPlayer target, long now) {
            if (centre.closerThan(target.blockPosition(), 10)) {
                var view = target.getChunkTrackingView();
                // Crossing a chunk border need not discard nearby chunks in
                // common, but neither a new chunk nor one that just left is covered.
                int shared = view.equals(chunks) ? tracked : tracked & footprint(centre, view);
                if (wasVisible || batch.size() > 0) {
                    int[] power = batch.snapshot();
                    long[] ports = batch.endpoints();
                    if (shared != tracked && power.length > 0) {
                        int n = 0;
                        for (int i = 0; i < power.length; i++) {
                            if (!inView(centre, shared, power[i])) continue;
                            power[n] = power[i];
                            if (ports.length != 0) ports[n] = ports[i];
                            n++;
                        }
                        power = Arrays.copyOf(power, n);
                        if (ports.length != 0) ports = Arrays.copyOf(ports, n);
                    }
                    PacketDistributor.sendToPlayer(target, new PowerSweep(centre, power, ports));
                    wasVisible = power.length > 0;
                }
                // A dry half-second still needs a receipt. Only players actually holding
                // a probe receive it, twice per second, with no visit to the pipe network.
                long[] samples = water.snapshot();
                if (shared != tracked && samples.length != 0)
                    samples = Arrays.stream(samples).filter(s -> inView(centre, shared, FlowReadings.route(s))).toArray();
                PacketDistributor.sendToPlayer(target, new WaterSweep(centre, now,
                        shared & water.completeChunks(), samples));
            }
            begin(target, now);
        }

        private void add(BlockPos from, BlockPos to, int amount, int out, int in) {
            int x = from.getX() - centre.getX();
            int y = from.getY() - centre.getY();
            int z = from.getZ() - centre.getZ();
            if (Math.abs(x) > CircuitTrace.RADIUS || Math.abs(z) > CircuitTrace.RADIUS || y < -16 || y > 15
                    || !chunks.contains(from.getX() >> 4, from.getZ() >> 4)
                    || !chunks.contains(to.getX() >> 4, to.getZ() >> 4)) return;
            Direction toward = Direction.getNearest(to.getX() - from.getX(), to.getY() - from.getY(),
                    to.getZ() - from.getZ(), null);
            if (toward != null) batch.add(CircuitTrace.pack(x, y, z, toward.ordinal(), amount), out, in);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            GlassPulse.expire(level, Long.MAX_VALUE);
            ACTIVE.remove(level);
        }
    }

    @SubscribeEvent
    public static void observe(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % PowerWindow.TICKS != 0) return;
        GlassPulse.expire(level, now);
        DemandDial.sampleAll(level);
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

    static boolean enabled(ServerLevel level) {
        return ACTIVE.containsKey(level);
    }

    /// A PipeTap may be sided or unsided, but it is not itself an attached pipe.
    /// Only observe the committed exchange at that position, never an invented neighbour.
    static void wetTap(ServerLevel level, BlockPos pos, int amount, boolean drawing, boolean hot) {
        var viewers = ACTIVE.get(level);
        if (viewers == null || amount <= 0) return;
        for (int i = 0; i < viewers.size(); i++) {
            var observer = viewers.get(i);
            if (!observer.chunks.contains(pos.getX() >> 4, pos.getZ() >> 4)) continue;
            var centre = observer.centre;
            int address = FlowReadings.tap(pos.getX() - centre.getX(), pos.getY() - centre.getY(),
                    pos.getZ() - centre.getZ(), drawing, hot);
            observer.water.add(address, amount);
        }
    }

    static void wetEdge(ServerLevel level, BlockPos from, BlockPos to, int amount, boolean hot) {
        var viewers = ACTIVE.get(level);
        if (viewers == null || amount <= 0) return;
        Direction side = Direction.getNearest(to.getX() - from.getX(), to.getY() - from.getY(),
                to.getZ() - from.getZ(), null);
        if (side == null) return;
        for (int i = 0; i < viewers.size(); i++) {
            var observer = viewers.get(i);
            if (!observer.chunks.contains(from.getX() >> 4, from.getZ() >> 4)
                    || !observer.chunks.contains(to.getX() >> 4, to.getZ() >> 4)) continue;
            var centre = observer.centre;
            int address = FlowReadings.address(from.getX() - centre.getX(), from.getY() - centre.getY(),
                    from.getZ() - centre.getZ(), side.ordinal(), hot);
            observer.water.add(address, amount);
        }
    }

    static void paid(ServerLevel level, BlockPos source, Link tail, int joules) {
        if (joules <= 0) return;
        var viewers = ACTIVE.get(level);
        if (viewers == null) return;
        BlockPos previous = source;
        int out = 0;
        for (var step = tail; step != null; step = step.previous()) {
            int in = step.part() == null ? 0 : step.part().id();
            for (int i = 0; i < viewers.size(); i++) viewers.get(i).add(previous, step.pos(), joules, out, in);
            previous = step.pos();
            out = in;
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
