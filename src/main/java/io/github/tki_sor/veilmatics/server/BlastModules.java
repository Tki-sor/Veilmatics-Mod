package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.HotBlast;
import net.minecraft.world.level.block.state.BlockState;
import static io.github.tki_sor.veilmatics.server.ModuleRule.keep;

/// A column is one continuous module, but each course is billed as its own
/// placed block. The assembly drawing has no ore, embers, coolant or charge.
final class BlastModules implements ModuleRule {
    @Override public boolean matches(BlockState state) {
        return state.getBlock() instanceof BlastFoundryBlock || state.getBlock() instanceof BlastSectionBlock;
    }

    @Override public boolean complete(Source src) {
        var pos = src.pos();
        var base = src.live().getBlock() instanceof BlastFoundryBlock ? pos : BlastSectionBlock.foot(src.level(), pos);
        if (base == null || !src.inside(base)) return false;
        var blast = BlastFoundryBlock.column(src.level(), base, src.level().getBlockState(base));
        if (!blast.ready()) return false;
        for (int k = 1; k <= blast.courses(); ++k)
            if (!src.inside(base.above(k))) return false;
        return true;
    }

    @Override public BlockState shell(BlockState state) {
        if (state.getBlock() instanceof BlastFoundryBlock)
            return keep(state, BlastFoundryBlock.FACING, BlastFoundryBlock.GENTLE, BlastFoundryBlock.ORE);
        return keep(state, BlastSectionBlock.COURSE, BlastSectionBlock.CROWN);
    }

    @Override public Note read(Source src) {
        if (src.live().getBlock() instanceof BlastFoundryBlock)
            return Note.of(BlastFoundryBlock.column(src.level(), src.pos(), src.live()).courses());
        return Note.EMPTY;
    }

    static HotBlast plan(BlockState shell, Note note) {
        return new HotBlast(Math.clamp(note.number(0), 0, HotBlast.MAX + 1), shell.getValue(BlastFoundryBlock.GENTLE));
    }

    @Override public boolean valid(Site site) {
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
