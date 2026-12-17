package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/// Ephemeral, per-level rate limits. Energy and work themselves belong to block entities.
public final class PowerCircuit {
    private static final Map<ServerLevel, PowerCircuit> GRIDS = new WeakHashMap<>();
    private final Long2ObjectOpenHashMap<PowerWindow> windows = new Long2ObjectOpenHashMap<>();
    /// Preserve all 64 bits of the world position. Zero denotes a normal
    /// conductor; -1 is a bridge underpass; positive lanes are stable local
    /// cable ids. A crossing may thus carry several independent 8 kW paths.
    private final Int2ObjectOpenHashMap<Long2ObjectOpenHashMap<PowerWindow>> channels = new Int2ObjectOpenHashMap<>();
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
        channels.values().removeIf(ledger -> {
            ledger.values().removeIf(w -> now - w.touched() > 80 || now < w.touched());
            return ledger.isEmpty();
        });
    }

    private PowerWindow window(long key, int lane) {
        var ledger = lane == 0 ? windows : channels.get(lane);
        return ledger == null ? null : ledger.get(key);
    }

    int available(BlockPos node, long now, long owner, int nominalJ, int capacityJ, int priority) {
        return available(node, now, owner, nominalJ, capacityJ, priority, 0);
    }

    int available(BlockPos node, long now, long owner, int nominalJ, int capacityJ, int priority, int lane) {
        var window = window(node.asLong(), lane);
        return window == null ? Math.min(nominalJ, capacityJ) : window.available(now, owner, nominalJ, capacityJ, priority);
    }

    int branchJ(BlockPos node, long now, long owner, int requestJ, int limitJ) {
        var window = windows.get(node.asLong());
        return window == null ? Math.min(requestJ, limitJ) : window.branchJ(now, owner, requestJ, limitJ);
    }

    void record(BlockPos node, long now, long owner, int nominalJ, int requestJ, int amount, int priority) {
        record(node, now, owner, nominalJ, requestJ, amount, priority, 0);
    }

    void record(BlockPos node, long now, long owner, int nominalJ, int requestJ, int amount, int priority, int lane) {
        long key = node.asLong();
        var ledger = lane == 0 ? windows : channels.get(lane);
        if (ledger == null) channels.put(lane, ledger = new Long2ObjectOpenHashMap<>());
        var window = ledger.get(key);
        if (window == null) ledger.put(key, window = new PowerWindow());
        window.record(now, owner, nominalJ, requestJ, amount, priority);
    }

    static boolean idle(ServerLevel level, BlockPos pos) {
        return idle(level, pos, 0);
    }

    static boolean idle(ServerLevel level, BlockPos pos, int lane) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.window(pos.asLong(), lane);
        return window == null || window.acceptsBurst(level.getGameTime());
    }

    /// Recovery is stricter than an opportunistic draw: a refused bid on
    /// any lane is evidence of a running line even when it paid nothing.
    static boolean settled(ServerLevel level, BlockPos pos) {
        var grid = GRIDS.get(level);
        if (grid == null) return true;
        long at = pos.asLong();
        long now = level.getGameTime();
        if (!clear(grid.windows.get(at), now)) return false;
        for (var other : grid.channels.values()) if (!clear(other.get(at), now)) return false;
        return true;
    }

    private static boolean clear(PowerWindow window, long now) {
        return window == null || window.acceptsBurst(now) && window.requestedJ(now) == 0;
    }

    public static int actualW(ServerLevel level, BlockPos pos) {
        return laneW(level, pos, false);
    }

    static int laneW(ServerLevel level, BlockPos pos, boolean lower) {
        return laneW(level, pos, lower ? -1 : 0);
    }

    public static int laneW(ServerLevel level, BlockPos pos, int lane) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.window(pos.asLong(), lane);
        return window == null ? 0 : 2 * window.actualJ(level.getGameTime());
    }

    record Reading(int paid, int demand) {}

    /// Read actual witnesses only. A roll spends its own work credit but
    /// receives electricity through the head. The trunk already books each
    /// roll; do not charge it again or turn nameplate capacity into demand.
    static Reading instrument(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (state.getBlock() instanceof OreCrusherBlock && !(state.getBlock() instanceof CrusherRollBlock)) {
            var shape = CrusherRollBlock.TRAIN.read(level, pos);
            if (shape.active() && pos.equals(shape.owner())) {
                var meter = meter(level);
                meter.include(pos.asLong());
                for (var roll : shape.parts()) meter.include(roll.asLong());
                return new Reading(2 * meter.actualJ(), 2 * meter.requestedJ());
            }
        }
        return new Reading(actualW(level,pos),requestedW(level,pos));
    }

    static PowerWindow.Station meter(ServerLevel level) {
        var grid = GRIDS.get(level);
        return new PowerWindow.Station(level.getGameTime(), grid == null ? ignored -> null : grid.windows::get);
    }

    public static int requestedW(ServerLevel level, BlockPos pos) {
        return requestedW(level, pos, 0);
    }

    public static int requestedW(ServerLevel level, BlockPos pos, int lane) {
        var grid = GRIDS.get(level);
        var window = grid == null ? null : grid.window(pos.asLong(), lane);
        return window == null ? 0 : 2 * window.requestedJ(level.getGameTime());
    }
}
