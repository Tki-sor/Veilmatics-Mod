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
    /// Only bridges have a second ledger. Keep the position intact, including
    /// on worlds with custom heights; each lane owns the usual half-second cap.
    private Long2ObjectOpenHashMap<PowerWindow> crossings;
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
        if (crossings != null) {
            crossings.values().removeIf(w -> now - w.touched() > 80 || now < w.touched());
            if (crossings.isEmpty()) crossings = null;
        }
    }

    private PowerWindow window(long key, boolean lower) {
        return lower ? crossings == null ? null : crossings.get(key) : windows.get(key);
    }

    int available(BlockPos node, long now, long owner, int nominalJ, int capacityJ, int priority) {
        return available(node, now, owner, nominalJ, capacityJ, priority, false);
    }

    int available(BlockPos node, long now, long owner, int nominalJ, int capacityJ, int priority, boolean lower) {
        var window = window(node.asLong(), lower);
        return window == null ? Math.min(nominalJ, capacityJ) : window.available(now, owner, nominalJ, capacityJ, priority);
    }

    int branchJ(BlockPos node, long now, long owner, int requestJ, int limitJ) {
        var window = windows.get(node.asLong());
        return window == null ? Math.min(requestJ, limitJ) : window.branchJ(now, owner, requestJ, limitJ);
    }

    void record(BlockPos node, long now, long owner, int nominalJ, int requestJ, int amount, int priority) {
        record(node, now, owner, nominalJ, requestJ, amount, priority, false);
    }

    void record(BlockPos node, long now, long owner, int nominalJ, int requestJ, int amount, int priority, boolean lower) {
        long key = node.asLong();
        if (lower && crossings == null) crossings = new Long2ObjectOpenHashMap<>();
        var ledger = lower ? crossings : windows;
        var window = ledger.get(key);
        if (window == null) ledger.put(key, window = new PowerWindow());
        window.record(now, owner, nominalJ, requestJ, amount, priority);
    }

    static boolean idle(ServerLevel level, BlockPos pos) {
        return idle(level, pos, false);
    }

    static boolean idle(ServerLevel level, BlockPos pos, boolean lower) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.window(pos.asLong(), lower);
        return window == null || window.acceptsBurst(level.getGameTime());
    }

    /// Recovery is stricter than an opportunistic draw: a refused bid on
    /// either lane is evidence of a running line even when it paid nothing.
    static boolean settled(ServerLevel level, BlockPos pos) {
        var grid = GRIDS.get(level);
        if (grid == null) return true;
        long at = pos.asLong();
        long now = level.getGameTime();
        return clear(grid.window(at, false), now) && clear(grid.window(at, true), now);
    }

    private static boolean clear(PowerWindow window, long now) {
        return window == null || window.acceptsBurst(now) && window.requestedJ(now) == 0;
    }

    public static int actualW(ServerLevel level, BlockPos pos) {
        return laneW(level, pos, false);
    }

    static int laneW(ServerLevel level, BlockPos pos, boolean lower) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.window(pos.asLong(), lower);
        return window == null ? 0 : 2 * window.actualJ(level.getGameTime());
    }

    static PowerWindow.Station meter(ServerLevel level) {
        var grid = GRIDS.get(level);
        return new PowerWindow.Station(level.getGameTime(), grid == null ? ignored -> null : grid.windows::get);
    }

    public static int requestedW(ServerLevel level, BlockPos pos) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.windows.get(pos.asLong());
        return window == null ? 0 : 2 * window.requestedJ(level.getGameTime());
    }
}
