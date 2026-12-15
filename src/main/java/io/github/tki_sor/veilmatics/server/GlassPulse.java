package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
    private static @Nullable Listener listener, heads;
    public static void receiveHead(Listener bridge) { heads = bridge; }
    static void discharge(Level level, BlockPos pos, int face, int amount) {
        if (level.isClientSide() && heads != null) heads.accept(level, pos, face, amount);
    }
    public static void receiveOnClient(Listener bridge) { listener = bridge; }
    private GlassPulse() {}

    static void commit(ServerLevel level, BlockPos pos, @Nullable Direction from, int exits,
                       int amount, int depth, boolean reverse, boolean hot) {
        int incoming = from == null ? 6 : from.ordinal();
        int ports = exits | (hot ? 64 : 0) | (reverse ? 128 : 0);
        int magnitude = amount >= 1000 ? 3 : amount >= 500 ? 2 : amount >= 250 ? 1 : 0;
        int flow = incoming | Math.min(7, depth) << 3 | magnitude << 6;
        level.blockEvent(pos, ContentRegistry.FLUID_PIPE.get(), ports, flow);
    }

    static boolean handle(Level level, BlockPos pos, int ports, int flow) {
        if ((ports & 63) == 0 || (flow & 7) > 6) return false;
        if (level.isClientSide() && listener != null) listener.accept(level, pos.immutable(), ports & 255, flow & 255);
        return true;
    }
}
