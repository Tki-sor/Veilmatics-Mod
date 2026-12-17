package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleRule.keep;

import io.github.tki_sor.veilmatics.server.HoistFrameBlock.Tray;
import io.github.tki_sor.veilmatics.simulation.HydraulicLift;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Copy the physical water circuit, never the geology of its current site.
final class HoistModules implements ModuleRule {
    @Override public boolean matches(BlockState state) {
        return state.getBlock() instanceof HydroHoistBlock || state.getBlock() instanceof HoistFrameBlock
                || state.getBlock() instanceof CrystalPanBlock;
    }

    @Override public boolean complete(Source src) {
        // A side pan is an optional retrofit, not part of the lift mast.
        // Its brine and partly crystallized charge stay in the original pan.
        if (src.live().getBlock() instanceof CrystalPanBlock) return true;
        var tower = HoistFrameBlock.RIG.read(src.level(), src.pos());
        if (!tower.active() || tower.owner() == null || !src.inside(tower.owner())) return false;
        for (var part : tower.parts()) if (!src.inside(part)) return false;
        return HydroHoistBlock.structure(src.level(), tower) != null;
    }

    @Override public BlockState shell(BlockState live) {
        if (live.getBlock() instanceof CrystalPanBlock) return keep(live, CrystalPanBlock.FACING);
        if (live.getBlock() instanceof HydroHoistBlock) return keep(live, HydroHoistBlock.FACING);
        if (live.getBlock() instanceof Tray) return keep(live, HoistFrameBlock.END, Tray.FACING);
        return keep(live, HoistFrameBlock.END);
    }

    @Override public Note read(Source src) {
        if (!(src.live().getBlock() instanceof HydroHoistBlock)) return Note.EMPTY;
        var lift = HydroHoistBlock.structure(src.level(), HoistFrameBlock.RIG.read(src.level(), src.pos()));
        return lift == null ? Note.EMPTY : lift.weights() == 0 ? Note.of(lift.tiers(), lift.trays())
                : Note.of(lift.tiers(), lift.trays(), lift.weights());
    }

    static HydraulicLift plan(Note note) {
        int height = Math.clamp(note.number(0), 1, HydraulicLift.HEIGHT);
        int weights = Math.clamp(note.number(2), 0, height * 4);
        return new HydraulicLift(height, Math.clamp(note.number(1), 0, HydraulicLift.capacity(height, weights)), weights);
    }

    @Override public boolean valid(Site site) {
        if (site.state().getBlock() instanceof CrystalPanBlock) return true;
        var p = site.pos();
        if (site.state().getBlock() instanceof Tray) {
            var dir = site.state().getValue(Tray.FACING);
            if (site.state().getBlock() instanceof HoistFrameBlock.Balance)
                return site.state().getValue(HoistFrameBlock.END) && HoistFrameBlock.mast(site.planned(p.relative(dir.getOpposite())));
            if (site.state().getValue(HoistFrameBlock.END) == Tray.follows(site.planned(p.relative(dir)), dir)) return false;
            for (int n = 1; n <= HydraulicLift.REACH; n++) {
                var back = site.planned(p.relative(dir.getOpposite(), n));
                if (HoistFrameBlock.mast(back)) return true;
                if (!Tray.follows(back, dir)) return false;
            }
            return false;
        }
        if (HoistFrameBlock.mast(site.state())) {
            var foot = site.planned(p.below());
            return (HoistFrameBlock.mast(foot) || isBase(foot))
                    && site.state().getValue(HoistFrameBlock.END) != HoistFrameBlock.mast(site.planned(p.above()));
        }
        int height = 0, count = 0, weights = 0;
        while (HoistFrameBlock.mast(site.planned(p.above(height + 1)))) {
            if (++height > HydraulicLift.HEIGHT) return false;
            for (var side : Direction.Plane.HORIZONTAL) {
                var elbow = p.above(height);
                var node = site.planned(elbow.relative(side));
                if (node != null && node.getBlock() instanceof HoistFrameBlock.Balance && node.getValue(Tray.FACING) == side) {
                    weights++;
                    continue;
                }
                for (int k = 1; k <= HydraulicLift.REACH; k++) {
                    if (!Tray.follows(site.planned(elbow.relative(side, k)), side)) break;
                    count++;
                }
            }
        }
        return height > 0 && site.note().number(0) == height && site.note().number(1) == count && site.note().number(2) == weights;
    }

    private static boolean isBase(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof HydroHoistBlock;
    }
}
