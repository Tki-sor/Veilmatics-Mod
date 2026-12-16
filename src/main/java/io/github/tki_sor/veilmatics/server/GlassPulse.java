package io.github.tki_sor.veilmatics.server;

import net.minecraft.world.level.block.Block;
import io.github.tki_sor.veilmatics.simulation.GlassDose;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// Only successful deliveries reach this point. The two unsigned bytes are a short, non-persistent signal.
public final class GlassPulse {
    @FunctionalInterface
    public interface Listener {
        void accept(Level world, BlockPos pos, int ports, int flow);
    }
    /// A tap counts actual transfers on one side of one pipe, never a simulated tank fill.
    /// Each adjoining pair produces one outward observation here and one inward next door.
    /// Consumers should sum one side only. The callback runs inside the successful root
    /// commit on the server thread; it must neither mutate the world nor start a transfer.
    @FunctionalInterface
    public interface FlowListener {
        void accept(BlockPos pipe, Direction face, boolean outbound, int amountMb, boolean hot);
    }

    private static final Map<ServerLevel, ArrayList<Subscription>> TAPS = new WeakHashMap<>();

    public static final class Subscription implements AutoCloseable {
        private final long deadline;
        private @Nullable FlowListener listener;
        private Subscription(long deadline, FlowListener listener) {
            this.deadline = deadline;
            this.listener = listener;
        }
        @Override public void close() { listener = null; }
    }

    /// For a temporary local reading. A forgotten tap expires after two minutes of world time.
    public static Subscription watch(ServerLevel level, FlowListener listener) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("Flow taps are server-thread only");
        var tap = new Subscription(level.getGameTime() + 2_400, listener);
        TAPS.computeIfAbsent(level, unused -> new ArrayList<>()).add(tap);
        return tap;
    }

    static boolean watched(ServerLevel level) { return !TAPS.isEmpty() && TAPS.containsKey(level); }

    static void expire(ServerLevel level, long now) {
        if (TAPS.isEmpty()) return;
        var taps = TAPS.get(level);
        if (taps == null) return;
        taps.removeIf(tap -> {
            if (tap.listener != null && now < tap.deadline) return false;
            tap.close();
            return true;
        });
        if (taps.isEmpty()) TAPS.remove(level);
    }

    static void face(ServerLevel level, BlockPos pos, Direction face, boolean outbound, int amount, boolean hot) {
        var taps = TAPS.get(level);
        if (taps == null) return;
        for (int i = 0, n = taps.size(); i < n; i++) {
            var tap = taps.get(i);
            FlowListener listener = tap.listener;
            if (listener != null && level.getGameTime() < tap.deadline)
                listener.accept(pos, face, outbound, amount, hot);
        }
    }

    private static @Nullable Listener listener, heads;
    public static void receiveHead(Listener bridge) { heads = bridge; }
    static void discharge(Level level, BlockPos pos, int face, int amount) {
        if (level.isClientSide() && heads != null) heads.accept(level, pos, face, amount);
    }
    public static void receiveOnClient(Listener bridge) { listener = bridge; }
    private GlassPulse() {}

    static void commit(ServerLevel level, BlockPos pos, Block block, @Nullable Direction from, int exits,
                       int amount, int depth, boolean reverse, boolean hot) {
        int source = from == null ? GlassDose.UNSPECIFIED : from.ordinal();
        int flags = (hot ? 64 : 0) | (reverse ? 128 : 0);
        while ((exits & GlassDose.SIDES) != 0) {
            int event = GlassDose.group(exits, source, depth, amount);
            int mask = event & GlassDose.SIDES;
            level.blockEvent(pos, block, mask | flags, event >>> 6);
            exits &= ~mask;
            source = GlassDose.UNSPECIFIED;
        }
    }

    /// A local client routing bit, derived from the installed block when the
    /// vanilla event is handled. The wire event is still just two bytes.
    public static final int ARCH = 1 << 8;

    static boolean handle(Level level, BlockPos pos, int ports, int flow) {
        return handle(level, pos, ports, flow, false);
    }

    static boolean handle(Level level, BlockPos pos, int ports, int flow, boolean arch) {
        if (!GlassDose.valid(ports, flow)) return false;
        if (level.isClientSide() && listener != null) listener.accept(level, pos.immutable(),
                (ports & 255) | (arch ? ARCH : 0), flow & 255);
        return true;
    }
}
