package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.SolarArc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import static io.github.tki_sor.veilmatics.simulation.SolarArc.*;

/// One sweep per tower, not one ticker per dish. A sweep stops at the first
/// intervening foundation, even if it has lost its crown. Neither an unloaded
/// neighbour nor a competing tower can give a station access to a distant bank.
public final class SolarField {
    private SolarField() {}

    public record Map(long mirrors, int height, int light, int issues) {
        static final Map CLEAR = new Map(0, 0, 0, 0);
        public int plates() { return Long.bitCount(mirrors); }
        public int code() { return SolarArc.encode(height, light, issues); }
    }

    public static int roof(Level level, BlockPos base) {
        for (int h = 1; h <= HEIGHT; h++) {
            var part = PowerCableBlock.loaded(level, base.above(h));
            if (part == null || !(part.getBlock() instanceof SunRiserBlock riser)) return 0;
            if (riser.crown()) return h;
        }
        return 0;
    }

    public static double bearing(Level level, BlockPos pos) {
        return level.environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE, pos);
    }

    static int irradiance(Level level, BlockPos pos) {
        if (level.dimensionType().hasCeiling() || !level.dimensionType().hasSkyLight()) return 0;
        return SolarArc.sunlight(bearing(level, pos), level.getRainLevel(1), level.getThunderLevel(1));
    }

    /// Height is stored in the high nibble, distance in the low. The first
    /// base shadows every later one, including when it lies inside the lane.
    public static int aim(Level level, BlockPos foot, int ray) {
        for (int d = 1; d <= reach(HEIGHT, ray); d++) {
            var base = foot.offset(d * east(ray), 0, d * south(ray));
            var state = PowerCableBlock.loaded(level, base);
            if (state == null) return 0;
            if (state.getBlock() instanceof SunwellBlock) {
                int height = roof(level, base);
                return inFocus(height, ray, d) ? (height << 4) | d : 0;
            }
        }
        return 0;
    }

    public static boolean clear(Level level, BlockPos base, int height, int ray, int step) {
        if (!inFocus(height, ray, step)) return false;
        for (int i = 1; i <= step; i++) {
            int top = high(height, step, i);
            for (int y = Math.max(0, low(height, step, i)); y <= top; y++) {
                var state = PowerCableBlock.loaded(level, base.offset(i * east(ray), y, i * south(ray)));
                if (state == null || !(state.isAir() || state.is(Blocks.GLASS)
                        || y == 0 && state.getBlock() instanceof HeliostatBlock
                        || y == 0 && i == 1 && state.getBlock() instanceof DuskGlassBlock)) return false;
            }
        }
        return true;
    }

    static Map inspect(ServerLevel level, BlockPos pos) {
        int height = roof(level, pos);
        if (height == 0) return Map.CLEAR;
        long active = 0;
        int issues = 0;
        for (int ray = 0; ray < RAYS; ray++) {
            int dx = east(ray), dz = south(ray);
            for (int d = 1; d <= reach(height, ray); d++) {
                var foot = pos.offset(d * dx, 0, d * dz);
                var state = PowerCableBlock.loaded(level, foot);
                if (state == null) { issues |= OFFLINE; break; }
                if (state.getBlock() instanceof SunwellBlock) break;
                if (d < start(ray) || !(state.getBlock() instanceof HeliostatBlock)) continue;
                if (state.getValue(HeliostatBlock.AIM) != opposite(ray)) issues |= TURNED;
                else if (!level.isAreaLoaded(foot, 2)) issues |= OFFLINE;
                else if (level.hasNeighborSignal(foot)) issues |= PARKED;
                else if (!SkyExposure.above(level, foot)) issues |= SHADED;
                else if (!clear(level, pos, height, ray, d)) issues |= BLOCKED;
                else active |= bit(ray, d);
            }
        }
        return new Map(active, height, irradiance(level, pos), issues);
    }
}
