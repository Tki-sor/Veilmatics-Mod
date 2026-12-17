package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;

/// Copy the repeater's physical pins and delay. Energized and side-locked are
/// measurements of the destination, never construction materials or settings.
final class RepeaterModule implements ModuleRule {
    @Override public boolean matches(BlockState state) { return state.is(Blocks.REPEATER); }

    @Override public BlockState shell(BlockState live) {
        return ModuleRule.keep(live, RepeaterBlock.FACING, RepeaterBlock.DELAY);
    }

    @Override public int sockets(BlockState shell, Note note) {
        var back = shell.getValue(RepeaterBlock.FACING);
        return ModuleRule.bit(back) | ModuleRule.bit(back.getOpposite());
    }

    @Override public boolean valid(Site site) {
        var at = site.pos().below();
        var foot = site.planned(at);
        if (foot == null) foot = PowerCableBlock.loaded(site.level(), at);
        return foot != null && foot.isFaceSturdy(site.level(), at, Direction.UP, SupportType.RIGID);
    }

    @Override public boolean removable(Source s) {
        return !s.live().getValue(RepeaterBlock.POWERED) && !s.live().getValue(RepeaterBlock.LOCKED)
                && !s.level().getBlockTicks().hasScheduledTick(s.pos(), Blocks.REPEATER);
    }

    static int joined(Site site, int exits) {
        var back = site.state().getValue(RepeaterBlock.FACING);
        return pin(site, exits, back) | pin(site, exits, back.getOpposite());
    }

    private static int pin(Site site, int exits, Direction face) {
        int bit = ModuleRule.bit(face);
        if ((exits & bit) == 0) return 0;
        var parts = Conduits.at(site.level(), site.pos().relative(face));
        var toward = face.getOpposite();
        var wire = Conduits.find(parts, LoomLinks.entry(parts, LoomPart.Kind.SIGNAL, toward));
        return wire != null && SignalLanes.contact(parts, wire, toward, site.state()) != 0 ? bit : 0;
    }

    @Override public void ready(Site site) {
        var level = site.level();
        var pos = site.pos();
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof RepeaterBlock repeater)) return;
        var observed = state.setValue(RepeaterBlock.LOCKED, repeater.isLocked(level, pos, state));
        if (observed != state) level.setBlock(pos, observed, Block.UPDATE_CLIENTS);
        level.neighborChanged(pos, level.getBlockState(pos.relative(observed.getValue(RepeaterBlock.FACING))).getBlock(), null);
    }
}
