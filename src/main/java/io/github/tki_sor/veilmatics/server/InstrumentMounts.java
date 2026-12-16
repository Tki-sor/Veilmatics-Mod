package io.github.tki_sor.veilmatics.server;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// Loaded instruments, addressed by the single block they observe. A replacement
/// may mount before its predecessor's setRemoved call. Match their inert tokens,
/// never the block entities (which would retain a chunk and level).
final class InstrumentMounts {
    static final class Token {}
    private static final class Clip {
        final Token[] at = new Token[6];
        int mask;
    }

    private final WeakHashMap<ServerLevel, Long2ObjectOpenHashMap<Clip>> levels = new WeakHashMap<>();

    int faces(ServerLevel level, BlockPos watched) {
        if (levels.isEmpty()) return 0;
        var map = levels.get(level);
        var clip = map == null ? null : map.get(watched.asLong());
        return clip == null ? 0 : clip.mask;
    }

    void remount(ServerLevel level, BlockPos site, Token owner, @Nullable Direction old, @Nullable Direction next) {
        if (old == next) return;
        var map = levels.get(level);
        if (old != null && map != null) {
            long key = site.relative(old).asLong();
            int face = old.getOpposite().ordinal();
            var clip = map.get(key);
            if (clip != null && clip.at[face] == owner) {
                clip.at[face] = null;
                clip.mask &= ~(1 << face);
                if (clip.mask == 0) map.remove(key);
                if (map.isEmpty() && next == null) levels.remove(level);
            }
        }
        if (next == null) return;
        if (map == null) {
            map = new Long2ObjectOpenHashMap<>();
            levels.put(level, map);
        }
        long key = site.relative(next).asLong();
        int face = next.getOpposite().ordinal();
        var clip = map.get(key);
        if (clip == null) map.put(key, clip = new Clip());
        clip.at[face] = owner;
        clip.mask |= 1 << face;
    }
}
