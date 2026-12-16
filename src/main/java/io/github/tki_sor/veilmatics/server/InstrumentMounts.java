package io.github.tki_sor.veilmatics.server;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// Loaded instruments, addressed by the single block they observe. Each type
/// owns an index. No polling, neighbour scan, retained chunks or client copies.
final class InstrumentMounts {
    private final WeakHashMap<ServerLevel, Long2ByteOpenHashMap> levels = new WeakHashMap<>();

    int faces(ServerLevel level, BlockPos watched) {
        if (levels.isEmpty()) return 0;
        var map = levels.get(level);
        return map == null ? 0 : map.get(watched.asLong());
    }

    void remount(ServerLevel level, BlockPos site, @Nullable Direction old, @Nullable Direction next) {
        if (old == next) return;
        var map = levels.get(level);
        if (old != null && map != null) {
            long key = site.relative(old).asLong();
            int rest = map.get(key) & ~(1 << old.getOpposite().ordinal());
            if (rest == 0) map.remove(key);
            else map.put(key, (byte)rest);
            if (map.isEmpty() && next == null) levels.remove(level);
        }
        if (next == null) return;
        if (map == null) {
            map = new Long2ByteOpenHashMap();
            levels.put(level, map);
        }
        long key = site.relative(next).asLong();
        map.put(key, (byte)(map.get(key) | 1 << next.getOpposite().ordinal()));
    }
}
