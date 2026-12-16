package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/// Ephemeral, per-level rate limits. Energy and work themselves belong to block entities.
public final class PowerCircuit {
    private static final Map<ServerLevel, PowerCircuit> GRIDS = new WeakHashMap<>();
    private final Long2ObjectOpenHashMap<PowerWindow> windows = new Long2ObjectOpenHashMap<>();
    private long lastSweep;

    private PowerCircuit() {}

    static PowerCircuit of(ServerLevel level, boolean write) {
        var grid = GRIDS.get(level);
        if (grid == null && write) {
            grid = new PowerCircuit();
            GRIDS.put(level, grid);
        }
        if (grid != null && write) grid.expire(level.getGameTime());
        return grid;
    }

    private void expire(long now) {
        if (now - lastSweep < 80 && now >= lastSweep) return;
        lastSweep = now;
        windows.values().removeIf(w -> now - w.touched() > 80 || now < w.touched());
    }

    int available(BlockPos node, long now, long owner, int nominalJ, int capacityJ, int priority) {
        var window = windows.get(node.asLong());
        return window == null ? Math.min(nominalJ, capacityJ) : window.available(now, owner, nominalJ, capacityJ, priority);
    }

    int branchJ(BlockPos node, long now, long owner, int requestJ, int limitJ) {
        var window = windows.get(node.asLong());
        return window == null ? Math.min(requestJ, limitJ) : window.branchJ(now, owner, requestJ, limitJ);
    }

    void record(BlockPos node, long now, long owner, int nominalJ, int requestJ, int amount, int priority) {
        long key = node.asLong();
        var window = windows.get(key);
        if (window == null) windows.put(key, window = new PowerWindow());
        window.record(now, owner, nominalJ, requestJ, amount, priority);
    }

    static boolean idle(ServerLevel level, BlockPos pos) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.windows.get(pos.asLong());
        return window == null || window.acceptsBurst(level.getGameTime());
    }

    public static int actualW(ServerLevel level, BlockPos pos) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.windows.get(pos.asLong());
        return window == null ? 0 : 2 * window.actualJ(level.getGameTime());
    }

    public static int requestedW(ServerLevel level, BlockPos pos) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.windows.get(pos.asLong());
        return window == null ? 0 : 2 * window.requestedJ(level.getGameTime());
    }
}
