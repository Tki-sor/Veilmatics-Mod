package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import io.github.tki_sor.veilmatics.server.ModuleRule.Site;
import io.github.tki_sor.veilmatics.server.ModuleRule.Source;
import io.github.tki_sor.veilmatics.simulation.GlassRun;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.PRODUCT;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;
import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;

/// Do not promise eight substrates on the blueprint and silently deliver
/// four glass blocks after pasting it, or steal another line's last roller.
final class WetBlueprint {
    private WetBlueprint() {}

    static Note rolls(Source source) {
        var ports = source.ports();
        if (crossings(source.level(), source.pos(), source.live(), ports, source::inside) != 0)
            throw new Refused(ROLL_CUT, source.pos());
        if (!(source.live().getBlock() instanceof GlassKilnBlock) || ports == null) return Note.EMPTY;
        var train = GlassTrain.survey(source.level(), source.pos(), ports.side(PRODUCT), null);
        var fault = issue(train);
        if (fault != CLEAR) throw new Refused(fault, train.end());
        int count = GlassRun.rollers(train.program());
        return count == 0 ? Note.EMPTY : train.coolers() != 0 ? Note.of(count, train.copper() == null ? 0 : 1, train.coolers())
                : train.copper() == null ? Note.of(count) : Note.of(count, 1);
    }

    private static ModuleIssue issue(GlassTrain train) {
        return switch (train.issue()) {
            case NONE -> CLEAR;
            case OFFLINE -> UNLOADED;
            case LONG -> ROLL_LIMIT;
            default -> ROLL_PATH;
        };
    }

    static int crossings(ServerLevel level, BlockPos pos, BlockState state,
                         @Nullable MachinePorts ports, Predicate<BlockPos> included) {
        if (state.getBlock() instanceof DraughtDuctBlock) {
            int result=0;
            for (var side:new Direction[] {state.getValue(DraughtDuctBlock.IN),state.getValue(DraughtDuctBlock.OUT)}) {
                var near=pos.relative(side);
                if (included.test(near) || level.isOutsideBuildHeight(near)) continue;
                var other=PowerCableBlock.loaded(level,near);
                if (other==null || other.getBlock() instanceof DraughtDuctBlock
                        && other.getValue(side==state.getValue(DraughtDuctBlock.OUT)?DraughtDuctBlock.IN:DraughtDuctBlock.OUT)==side.getOpposite()
                        || side==Direction.DOWN && side==state.getValue(DraughtDuctBlock.IN)
                        && other.getBlock() instanceof CoolingHoodBlock
                        || side==state.getValue(DraughtDuctBlock.IN) && ExhaustBank.body(other)
                        && ReturnCasingBlock.open(other,side.getOpposite())
                        || side==Direction.UP && side==state.getValue(DraughtDuctBlock.OUT)
                        && other.getBlock() instanceof DraftStackBlock) result|=bit(side);
            }
            return result;
        }
        if (state.getBlock() instanceof DraftStackBlock) {
            int joined = 0;
            for (var side : new Direction[]{Direction.UP,Direction.DOWN}) {
                var near = pos.relative(side);
                if (included.test(near) || level.isOutsideBuildHeight(near)) continue;
                var other = PowerCableBlock.loaded(level,near);
                if (other == null || other.getBlock() instanceof DraftStackBlock
                        || side == Direction.DOWN && (ExhaustBank.body(other) && ReturnCasingBlock.open(other,Direction.UP)
                        || other.getBlock() instanceof DraughtDuctBlock && other.getValue(DraughtDuctBlock.OUT)==Direction.UP))
                    joined |= bit(side);
            }
            return joined;
        }
        if (state.getBlock() instanceof CoolingHoodBlock) {
            int result=0;
            var support = pos.below();
            if (!included.test(support) && !level.isOutsideBuildHeight(support)) {
                var foot=PowerCableBlock.loaded(level,support);
                if (foot==null || foot.getBlock() instanceof AnnealingRollBlock) result|=bit(Direction.DOWN);
            }
            var top=pos.above();
            if (!included.test(top) && !level.isOutsideBuildHeight(top)) {
                var hood=PowerCableBlock.loaded(level,top);
                if (hood==null || hood.getBlock() instanceof DraughtDuctBlock && hood.getValue(DraughtDuctBlock.IN)==Direction.DOWN)
                    result|=bit(Direction.UP);
            }
            return result;
        }
        if (state.getBlock() instanceof WindingHeadBlock) {
            var toward = state.getValue(WindingHeadBlock.FACING);
            var target = pos.relative(toward);
            if (included.test(target) || level.isOutsideBuildHeight(target)) return 0;
            var old = PowerCableBlock.loaded(level, target);
            return old == null || old.getBlock() instanceof AnnealingRollBlock ? bit(toward) : 0;
        }
        boolean roll = state.getBlock() instanceof AnnealingRollBlock;
        if (!roll && ports == null) return 0;
        var out = roll ? state.getValue(AnnealingRollBlock.FACING) : ports.side(PRODUCT);
        int result = 0;
        for (var side : FluidPipeBlock.SIDES) {
            if (side != out && !roll) continue;
            var next = pos.relative(side);
            if (included.test(next) || level.isOutsideBuildHeight(next)) continue;
            var old = PowerCableBlock.loaded(level, next);
            if (old == null || side == out && old.getBlock() instanceof AnnealingRollBlock
                    || roll && (side == Direction.UP && old.getBlock() instanceof CoolingHoodBlock
                        || WindingHeadBlock.pointsAt(old, side.getOpposite())
                        || side.getAxis().isHorizontal() && GlassTrain.feeds(level, next, old, side.getOpposite(), null)))
                result |= bit(side);
        }
        return result;
    }

    static ModuleIssue readiness(Site site) {
        var block = site.state().getBlock();
        if (block instanceof GlassKilnBlock) {
            var ports = site.ports();
            if (ports == null) return UNKNOWN;
            var train = GlassTrain.survey(site.level(), site.pos(), ports.side(PRODUCT), site.drawing());
            var fault = issue(train);
            if (fault != CLEAR) return fault;
            if (GlassRun.rollers(train.program()) != site.note().number(0)
                    || (train.copper() != null) != (site.note().number(1) == 1)
                    || train.coolers() < site.note().number(2)) return ROLL_CUT;
        }
        if (block instanceof CrystalRetortBlock)
            return bank(site, CrystalBedBlock.GARDEN, site.note().number(0));
        if (block instanceof SurgeTankBlock)
            return bank(site, CisternBlock.BANK, site.note().number(1));
        if (block instanceof RefluxStillBlock)
            return bank(site, RefluxStillBlock.TOWER, -1);
        return CLEAR;
    }

    /// One bounded walk per controller, not per attached tile. The draft
    /// contains all rotated parts; never include neighbours from the old yard.
    private static ModuleIssue bank(Site site, PlantShape shape, int expected) {
        var view = shape.plan(site.pos(), site::planned);
        if (view.status() == PlantShape.Status.TOO_LARGE) return SIZE;
        if (view.status() == PlantShape.Status.CONFLICT) return CROSSED;
        if (!site.pos().equals(view.owner()) || expected >= 0 && expected != view.parts().size()) return SPLIT;
        return CLEAR;
    }
}
