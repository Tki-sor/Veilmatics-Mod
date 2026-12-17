package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.CapacitorBankBlock.CHARGE;

/// A head sees up to sixteen connected banks, nearest first. Each payment
/// moves a whole card between two real blocks; the grid never sees a second
/// copy of that charge through another head on the same copper straps.
final class CapacitorBus {
    static final int LIMIT = Electrical.CAPACITOR_LIMIT;
    private static final int STEP = Electrical.STORAGE_STEP_J;
    private static final Direction[] SIDES = Direction.values();

    private final ArrayList<BlockPos> cells = new ArrayList<>(LIMIT);
    private final ArrayList<BlockPos> heads = new ArrayList<>(2);
    private final LongOpenHashSet seen = new LongOpenHashSet(LIMIT);
    private @Nullable BlockPos take, fill;
    private int stored;
    private boolean partial;

    private CapacitorBus() {}

    static boolean adjacent(ServerLevel level, BlockPos pos) {
        var cursor = pos.mutable();
        for (var side : SIDES) {
            var other = PowerCableBlock.loaded(level, cursor.setWithOffset(pos, side));
            if (other != null && other.getBlock() instanceof CapacitorBankBlock) return true;
        }
        return false;
    }

    static @Nullable CapacitorBus attached(ServerLevel level, BlockPos pos) {
        return adjacent(level, pos) ? inspect(level, pos) : null;
    }

    static CapacitorBus inspect(Level level, BlockPos pos) {
        var bus = new CapacitorBus();
        var here = PowerCableBlock.loaded(level, pos);
        if (here != null && here.getBlock() instanceof CapacitorBankBlock) bus.include(pos, here);
        else bus.around(level, pos, null);
        for (int i = 0; i < bus.cells.size(); ++i) {
            var p = bus.cells.get(i);
            bus.around(level, p, PowerCableBlock.loaded(level, p));
        }
        return bus;
    }

    private void around(Level level, BlockPos center, @Nullable BlockState card) {
        var pos = center.mutable();
        for (var side : SIDES) {
            pos.setWithOffset(center, side);
            if (seen.contains(pos.asLong())) continue;
            var other = PowerCableBlock.loaded(level, pos);
            if (other == null) {
                if (card != null && card.getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(side)))
                    partial = true;
                continue;
            }
            if (other.getBlock() instanceof CapacitorBankBlock) {
                if (level instanceof ServerLevel server && !PowerCableBlock.activePosition(server, pos)) partial = true;
                else if (cells.size() < LIMIT) include(pos, other);
            } else if (other.getBlock() instanceof PowerAccumulatorBlock && card != null && seen.add(pos.asLong())) {
                heads.add(pos.immutable());
            }
        }
    }

    private void include(BlockPos cursor, BlockState state) {
        var pos = cursor.immutable();
        cells.add(pos);
        seen.add(pos.asLong());
        int pulses = state.getValue(CHARGE);
        stored += pulses * STEP;
        if (pulses > 0) take = pos;
        if (fill == null && pulses < PowerAccumulatorBlock.CAPACITY) fill = pos;
    }

    int size() { return cells.size(); }
    int capacityJ() { return size() * Electrical.ACCUMULATOR_J; }
    int chargeJ() { return stored; }
    boolean hosted() { return !heads.isEmpty(); }
    boolean partial() { return partial; }

    /// A cable snapshot can reach multiple boxes wired to the same stack.
    int uniqueJ(ServerLevel level, LongOpenHashSet counted) {
        int extra = 0;
        for (var cell : cells) {
            if (counted.add(cell.asLong())) extra += level.getBlockState(cell).getValue(CHARGE) * STEP;
        }
        return extra;
    }

    /// Prefer the nearest charged cell. On a dry run two distinct terminals
    /// on one stack cannot each budget the very same indivisible card.
    boolean pickCard(ServerLevel level, @Nullable Long2IntOpenHashMap reserved) {
        if (stored == 0) return false;
        for (var cell : cells) {
            long key = cell.asLong();
            int used = reserved == null ? 0 : reserved.get(key);
            var state = PowerCableBlock.loaded(level, cell);
            if (state == null || !(state.getBlock() instanceof CapacitorBankBlock)
                    || state.getValue(CHARGE) * STEP <= used) continue;
            if (reserved != null) reserved.addTo(key, STEP);
            take = cell;
            return true;
        }
        return false;
    }

    static void wake(ServerLevel level, BlockPos change) {
        inspect(level, change).wakeHeads(level);
    }

    private void wakeHeads(ServerLevel level) {
        for (var pos : heads) {
            var state = PowerCableBlock.loaded(level, pos);
            if (state != null && state.getBlock() instanceof PowerAccumulatorBlock
                    && PowerCableBlock.activePosition(level, pos)) PowerAccumulatorBlock.requestCharge(level, pos, state);
        }
    }

    /// Both sides change on the server thread. Do not notify either the
    /// comparator or a second collector until the head accepts its side.
    boolean move(ServerLevel level, int localJ, boolean storing, IntPredicate settle) {
        var pos = storing ? fill : take;
        if (pos == null || !PowerCableBlock.activePosition(level, pos)) return false;
        var before = level.getBlockState(pos);
        if (!(before.getBlock() instanceof CapacitorBankBlock)) return false;
        int delta = storing ? 1 : -1;
        int pulses = before.getValue(CHARGE) + delta;
        if (pulses < 0 || pulses > PowerAccumulatorBlock.CAPACITY) return false;
        var after = before.setValue(CHARGE, pulses);
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        if (!level.setBlock(pos, after, flags)) return false;
        if (!settle.test(localJ - delta * STEP)) {
            if (level.getBlockState(pos) == after) level.setBlock(pos, before, flags);
            return false;
        }
        ComparatorOutput.update(level, pos, after.getBlock());
        wakeHeads(level);
        return true;
    }
}
