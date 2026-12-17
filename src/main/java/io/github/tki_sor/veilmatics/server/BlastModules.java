package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.HotBlast;
import net.minecraft.world.level.block.state.BlockState;
import static io.github.tki_sor.veilmatics.server.ModuleRule.keep;

/// A column is one continuous module, but each course is billed as its own
/// placed block. The assembly drawing has no ore, embers, coolant or charge.
final class BlastModules implements ModuleRule {
    @Override public boolean matches(BlockState state) {
        return state.getBlock() instanceof BlastFoundryBlock || state.getBlock() instanceof BlastSectionBlock
                || state.getBlock() instanceof BlastStoveBlock;
    }

    @Override public boolean complete(Source src) {
        var pos = src.pos();
        if (src.live().getBlock() instanceof BlastStoveBlock) {
            pos = pos.relative(src.live().getValue(BlastStoveBlock.FACING).getOpposite());
            if (!src.inside(pos) || !(src.level().getBlockState(pos).getBlock() instanceof BlastSectionBlock)) return false;
        }
        var base = src.live().getBlock() instanceof BlastFoundryBlock ? pos : BlastSectionBlock.foot(src.level(), pos);
        if (base == null || !src.inside(base)) return false;
        var blast = BlastFoundryBlock.column(src.level(), base, src.level().getBlockState(base));
        if (!blast.ready()) return false;
        for (int k = 1; k <= blast.courses(); ++k)
            if (!src.inside(base.above(k))) return false;
        int mask = BlastStoveBlock.mounts(src.level(), base, blast.courses());
        if (mask < 0) return false;
        mask = (mask | mask >>> 12) & 0xfff;
        while (mask != 0) {
            int bit = Integer.numberOfTrailingZeros(mask);
            if (!src.inside(base.above(bit / 4 + 1).relative(BlastStoveBlock.radial(bit)))) return false;
            mask &= mask - 1;
        }
        return true;
    }

    @Override public BlockState shell(BlockState state) {
        if (state.getBlock() instanceof BlastFoundryBlock)
            return keep(state, BlastFoundryBlock.FACING, BlastFoundryBlock.GENTLE, BlastFoundryBlock.ORE);
        if (state.getBlock() instanceof BlastStoveBlock)
            return keep(state, BlastStoveBlock.FACING, BlastStoveBlock.HEAD, BlastStoveBlock.FOOT);
        return keep(state, BlastSectionBlock.COURSE, BlastSectionBlock.CROWN);
    }

    @Override public Note read(Source src) {
        if (src.live().getBlock() instanceof BlastFoundryBlock) {
            var stack = BlastFoundryBlock.column(src.level(), src.pos(), src.live());
            int gear = stack.ready() ? Math.max(0, BlastStoveBlock.mounts(src.level(), src.pos(), stack.courses())) : 0;
            return gear == 0 ? Note.of(stack.courses())
                    : Note.of(stack.courses(), Integer.bitCount(gear & 0xfff), Integer.bitCount(gear >>> 12));
        }
        return Note.EMPTY;
    }

    static HotBlast plan(BlockState shell, Note note) {
        return new HotBlast(Math.clamp(note.number(0), 0, HotBlast.MAX + 1), shell.getValue(BlastFoundryBlock.GENTLE));
    }

    static int power(BlockState state, Note note) {
        return duty(state, note, HotBlast.Load::watts);
    }

    static int water(BlockState state, Note note) {
        return duty(state, note, HotBlast.Load::coolantPerMinute);
    }

    /// A cold module has no reserved heat or selected input. Quote the larger
    /// sustained demand of the actual ore and steel recipes it can run.
    private static int duty(BlockState state, Note note, java.util.function.ToIntFunction<HotBlast.Load> measure) {
        var stack = plan(state, note);
        if (!stack.ready()) return 0;
        int stoves = Math.clamp(note.number(1), 0, stack.courses() * 4);
        int coils = Math.clamp(note.number(2), 0, stack.courses() * 4 - stoves);
        var ore = new HotBlast.Load(stack, stoves, HotBlast.IRON, coils, 0);
        int draw = measure.applyAsInt(ore);
        return ore.canAlloy() ? Math.max(draw, measure.applyAsInt(new HotBlast.Load(stack, stoves, HotBlast.STEEL))) : draw;
    }

    @Override public boolean valid(Site site) {
        if (site.state().getBlock() instanceof BlastStoveBlock bank) {
            var side = site.state().getValue(BlastStoveBlock.FACING);
            var course = site.planned(site.pos().relative(side.getOpposite()));
            return course != null && course.getBlock() instanceof BlastSectionBlock
                    && site.state().getValue(BlastStoveBlock.HEAD) != bank.joined(site.planned(site.pos().above()), side)
                    && site.state().getValue(BlastStoveBlock.FOOT) != bank.joined(site.planned(site.pos().below()), side);
        }
        boolean foot = site.state().getBlock() instanceof BlastFoundryBlock;
        int offset = foot ? 0 : site.state().getValue(BlastSectionBlock.COURSE);
        var base = site.pos().below(offset);
        var body = site.planned(base);
        if (body == null || !(body.getBlock() instanceof BlastFoundryBlock)) return false;
        var blast = plan(body, site.plannedNote(base));
        if (!blast.ready() || offset > blast.courses()) return false;
        for (int k = 1; k <= blast.courses(); ++k) {
            var part = site.planned(base.above(k));
            if (part == null || !(part.getBlock() instanceof BlastSectionBlock)
                    || part.getValue(BlastSectionBlock.COURSE) != k || part.getValue(BlastSectionBlock.LIT)
                    || part.getValue(BlastSectionBlock.CROWN) != (k == blast.courses())) return false;
        }
        return true;
    }
}
