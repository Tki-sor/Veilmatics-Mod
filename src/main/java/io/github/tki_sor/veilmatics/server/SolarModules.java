package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.simulation.SolarArc.*;

import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Only axes and human controls travel. There is no saved sunlight,
/// charge, sand heat, steam, water, crown brightness or moving pose.
final class SolarModules implements ModuleRule {
    @Override public boolean matches(BlockState live) {
        var b = live.getBlock();
        return b instanceof SunwellBlock || b instanceof SunRiserBlock
                || b instanceof HeliostatBlock || b instanceof DuskGlassBlock;
    }

    @Override public BlockState shell(BlockState live) {
        if (live.getBlock() instanceof HeliostatBlock) return ModuleRule.keep(live, HeliostatBlock.AIM);
        if (live.getBlock() instanceof SunRiserBlock) return live.getBlock().defaultBlockState();
        if (live.getBlock() instanceof DuskGlassBlock) return ModuleRule.keep(live, DuskGlassBlock.SOCKET);
        return ModuleRule.keep(live, SunwellBlock.FACING);
    }

    @Override public BlockState rotate(BlockState shell, Rotation rotation) {
        // The eight mirror bearings include diagonals, not just the four
        // direction-valued properties understood by the general fitter.
        return shell.rotate(rotation);
    }

    private interface Parts extends Function<BlockPos, @Nullable BlockState> {}

    private static Parts selected(Source s) {
        // In particular, the two matching halves of a drawing must never
        // be supplied by an unselected continuation of its vertical mast.
        return p -> s.inside(p) ? PowerCableBlock.loaded(s.level(), p) : null;
    }

    private static int height(Parts parts, BlockPos base) {
        for (int i = 1; i <= HEIGHT; ++i) {
            var state = parts.apply(base.above(i));
            if (state == null || !(state.getBlock() instanceof SunRiserBlock riser)) return 0;
            if (riser.crown()) return i;
        }
        return 0;
    }

    private static boolean rooted(Parts parts, BlockPos p) {
        for (int drop = 1; drop <= HEIGHT; ++drop) {
            var foot = p.below(drop);
            var state = parts.apply(foot);
            if (state == null) return false;
            if (state.getBlock() instanceof SunwellBlock) return height(parts, foot) >= drop;
            if (!(state.getBlock() instanceof SunRiserBlock riser) || riser.crown()) return false;
        }
        return false;
    }

    @Override public boolean complete(Source s) {
        if (s.live().getBlock() instanceof SunwellBlock) return height(selected(s), s.pos()) > 0;
        if (s.live().getBlock() instanceof SunRiserBlock) return rooted(selected(s), s.pos());
        return true;
    }

    /// Design capacity: count selected mirrors aimed at this receiver,
    /// respecting the nearest tower in a row. Do not sample weather,
    /// redstone, shadows of the old site or unselected generation.
    private static int count(Parts parts, BlockPos base, int h) {
        int n = 0;
        for (int ray = 0; ray < RAYS; ++ray) {
            for (int d = 1; d <= reach(h, ray); ++d) {
                var m = parts.apply(base.offset(d * east(ray), 0, d * south(ray)));
                if (m == null) continue;
                if (m.getBlock() instanceof SunwellBlock) break;
                if (d >= start(ray) && m.getBlock() instanceof HeliostatBlock
                        && m.getValue(HeliostatBlock.AIM) == opposite(ray)) ++n;
            }
        }
        return n;
    }

    @Override public Note read(Source s) {
        if (s.live().getBlock() instanceof SunwellBlock) {
            var parts = selected(s);
            int h = height(parts, s.pos());
            return Note.of(h, count(parts, s.pos(), h));
        }
        if (s.live().getBlock() instanceof DuskGlassBlock
                && TransportBlockEntity.present(s.level(), s.pos()) instanceof SandReservoir glass
                && glass.follow()) return Note.of(1);
        return Note.EMPTY;
    }

    static int rating(Note note) {
        int h = note.number(0);
        if (h < 1 || h > HEIGHT) return 0;
        return Math.min(MAX_W, PANEL_W * Math.clamp(note.number(1), 0, sites(h)));
    }

    /// An incoming tower mustn't steal a working mirror from a more
    /// distant receiver. An unbound spare mirror may still dock.
    private static boolean diverts(Site s) {
        for (int ray = 0; ray < RAYS; ++ray) {
            for (int d = 1; d < reach(HEIGHT, ray); ++d) {
                var p = s.pos().offset(d * east(ray), 0, d * south(ray));
                var m = PowerCableBlock.loaded(s.level(), p);
                if (m == null || m.getBlock() instanceof SunwellBlock) break;
                if (m.getBlock() instanceof HeliostatBlock && m.getValue(HeliostatBlock.AIM) == opposite(ray)
                        && (SolarField.aim(s.level(), p, opposite(ray)) & 15) > d) return true;
            }
        }
        return false;
    }

    private static boolean shaded(Site s) {
        if (!SkyExposure.above(s.level(), s.pos())) return true;
        var air = Blocks.AIR.defaultBlockState();
        var lower = air;
        // Also reject a projected opaque roof within the same drawing.
        for (int i = 1; i <= ModuleSpan.HEIGHT; ++i) {
            var next = s.planned(s.pos().above(i));
            var upper = next == null ? air : next;
            if ((upper != air || lower != air) && SkyExposure.stops(upper, lower)) return true;
            lower = upper;
        }
        return false;
    }

    /// Only a reflector with its matching receiver in the drawing is a
    /// promised ray. A spare or part-row keeps its bearing as an open end.
    private static ModuleIssue inspectMirror(Site s) {
        int aim = s.state().getValue(HeliostatBlock.AIM);
        boolean cut = false;
        for (int d = 1; d <= reach(HEIGHT, aim); ++d) {
            var base = s.pos().offset(d * east(aim), 0, d * south(aim));
            var other = s.planned(base);
            if (other == null) {
                var ground = PowerCableBlock.loaded(s.level(), base);
                if (ground != null && ground.getBlock() instanceof SunwellBlock) cut = true;
                continue;
            }
            if (!(other.getBlock() instanceof SunwellBlock)) continue;
            int h = height(s::planned, base);
            if (!inFocus(h, aim, d)) return ModuleIssue.CLEAR;
            if (cut) return ModuleIssue.OPTICAL;
            var stop = SolarField.obstruction(s.level(), base, h, opposite(aim), d, s::planned);
            if (stop != null && !s.level().hasChunkAt(stop)) return ModuleIssue.UNLOADED;
            return stop != null || shaded(s) ? ModuleIssue.OPTICAL : ModuleIssue.CLEAR;
        }
        return ModuleIssue.CLEAR;
    }

    @Override public ModuleIssue readiness(Site s) {
        var b = s.state().getBlock();
        if (b instanceof SunwellBlock) {
            int h = height(s::planned, s.pos());
            if (h == 0 || h != s.note().number(0) || count(s::planned, s.pos(), h) != s.note().number(1))
                return ModuleIssue.SPLIT;
            if (diverts(s)) return ModuleIssue.OPTICAL;
        } else if (b instanceof SunRiserBlock) {
            if (!rooted(s::planned, s.pos())) return ModuleIssue.SPLIT;
        } else if (b instanceof HeliostatBlock) return inspectMirror(s);
        return ModuleIssue.CLEAR;
    }

    @Override public boolean install(Site s) {
        if (!(s.state().getBlock() instanceof DuskGlassBlock)) return true;
        if (!(s.level().getBlockEntity(s.pos()) instanceof SandReservoir glass)) return false;
        glass.configure(s.note().number(0) == 1);
        return true;
    }

    @Override public void ready(Site s) {
        if (!(s.state().getBlock() instanceof SunwellBlock)) return;
        PowerCableBlock.refreshMachinePorts(s.level(), s.pos(), s.state());
        FluidPipeBlock.refreshMachinePorts(s.level(), s.pos(), s.state());
    }
}
