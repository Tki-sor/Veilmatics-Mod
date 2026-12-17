package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// An advisory for a continuous, unobstructed glass route. A connection can
/// merge two long branches even when the player is placing only one new pipe.
/// Walk the proposed additions in build order so the first overrun has a real
/// position. No part of this quote is authoritative for placement or pumping.
record PipeReserve(int segments, boolean partial, @Nullable BlockPos split) {
    private static final Direction[] SIDES = Direction.values();
    static final int LIMIT = ProcessWater.PIPE_LIMIT;
    static final PipeReserve NONE = new PipeReserve(0, false, null);

    interface Survey {
        /// Open faces of the bore entered here, zero at a terminal or cap,
        /// negative at the edge of the loaded survey.
        int read(BlockPos pos, Direction face);
    }

    static PipeReserve measure(Set<BlockPos> additions, Survey live) {
        if (additions.isEmpty()) return NONE;
        var queue = new BlockPos[LIMIT];
        var faces = new int[LIMIT];
        var seen = new Long2IntOpenHashMap(LIMIT);
        int size = 0, head = 0;
        boolean partial = false;
        var next = new BlockPos.MutableBlockPos();
        for (var added : additions) {
            if (size == LIMIT) return new PipeReserve(size + 1, partial, added);
            queue[size] = added;
            faces[size++] = 63;
            seen.put(added.asLong(), 63);
            // The route was checked for continuity and de-duplicated. Each
            // prefix is one line, so all earlier discoveries are still valid.
            while (head < size) {
                var pos = queue[head];
                int open = faces[head++];
                for (Direction side : SIDES) {
                    if ((open & 1 << side.ordinal()) == 0) continue;
                    next.setWithOffset(pos, side);
                    long at = next.asLong();
                    var entry = side.getOpposite();
                    int bit = 1 << entry.ordinal();
                    int known = seen.get(at);
                    if ((known & bit) != 0) continue;
                    // A future addition is still air in the live survey.
                    int mask = live.read(next, entry);
                    if (mask < 0) {
                        partial = true;
                        continue;
                    }
                    if ((mask & bit) == 0) continue;
                    if (size == LIMIT) return new PipeReserve(size + 1, partial, added);
                    seen.put(at, known | mask); // a crossover can cost one bore per axis
                    queue[size] = next.immutable();
                    faces[size++] = mask;
                }
            }
        }
        return new PipeReserve(size, partial, null);
    }
}
