package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// A deliberate, read-only local probe. Never drive a network sweep from a
/// renderer or from a bare position: two adjacent windows can show two jobs.
public final class LoomHydraulics {
    private LoomHydraulics() {}

    public record Gauge(boolean steam, boolean hot, int length, int stored, int capacity,
                        int sources, int ready, int users, boolean limited) {}

    public static @Nullable Gauge read(ServerLevel level, BlockPos pos, int id) {
        if (id <= 0 || !PowerCableBlock.activePosition(level, pos)) return null;
        var lane = Conduits.find(level, pos, id);
        if (lane == null) return null;
        if (lane.kind() == LoomPart.Kind.STEAM) {
            var f = SteamMain.inspect(level, pos, id);
            return new Gauge(true, false, f.length(), 0, 0, f.sources(), f.ready(), f.uses(), f.limited());
        }
        if (lane.kind() != LoomPart.Kind.WATER) return null;
        var run = FluidLine.tapped(level, pos, id, false);
        if (!run.exhausted() && run.capacity() == 0) run = FluidLine.tapped(level, pos, id, true);
        return new Gauge(false, run.hot(), run.length(), run.capacity() - run.room(), run.capacity(),
                0, 0, run.machines(), run.exhausted());
    }

    public static Component info(ServerLevel level, BlockPos pos, int id) {
        var g = read(level, pos, id);
        if (g == null) return Component.empty();
        if (g.steam()) return g.sources() == 0
                ? Component.translatable("status.veilmatics.steam_duct.dry", SteamCourse.REACH)
                : Component.translatable("status.veilmatics.steam_duct.line", g.sources(), g.ready(), g.users());
        if (g.limited()) return Component.translatable("status.veilmatics.line.limit", FluidLine.MAX_PIPES);
        if (g.capacity() == 0) return Component.translatable("status.veilmatics.line.empty");
        return Component.translatable("status.veilmatics.line." + (g.hot() ? "lava" : "water"),
                g.length(), g.users(), EngineeringUnits.volume(g.stored()), EngineeringUnits.volume(g.capacity()));
    }
}
