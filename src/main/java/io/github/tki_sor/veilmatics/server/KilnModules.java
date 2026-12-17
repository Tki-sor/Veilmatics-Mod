package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.tki_sor.veilmatics.server.ModuleRule.keep;

/// A drawing records which collars belong to each kiln. It never contains
/// timber, charcoal, heat credit, a frozen shutter or a partly fired charge.
final class KilnModules implements ModuleRule {
    private static final Direction[] FACES = Direction.values();

    @Override public boolean matches(BlockState state) {
        return state.getBlock() instanceof CharcoalKilnBlock || state.getBlock() instanceof KilnChamberBlock;
    }

    @Override public boolean complete(Source src) {
        if (src.live().getBlock() instanceof KilnChamberBlock) {
            var base = src.pos().relative(src.live().getValue(KilnChamberBlock.FACING));
            return src.inside(base) && src.level().getBlockState(base).getBlock() instanceof CharcoalKilnBlock;
        }
        if (!src.level().isAreaLoaded(src.pos(), 1)) return false;
        int sockets = KilnChamberBlock.sockets(src.level(), src.pos());
        for (var direction : FACES) {
            if ((sockets & ModuleRule.bit(direction)) != 0 && !src.inside(src.pos().relative(direction))) return false;
        }
        var unit = ProcessBuffer.get(src.level(), src.pos(), false);
        return unit == null || unit.kiln == null || (unit.kiln.sockets & ~sockets) == 0;
    }

    @Override public BlockState shell(BlockState state) {
        if (state.getBlock() instanceof KilnChamberBlock) return keep(state, KilnChamberBlock.FACING);
        return keep(state, CharcoalKilnBlock.FACING, CharcoalKilnBlock.RECOVERY);
    }

    @Override public Note read(Source src) {
        return src.live().getBlock() instanceof CharcoalKilnBlock
                ? Note.of(KilnChamberBlock.sockets(src.level(), src.pos())) : Note.EMPTY;
    }

    @Override public boolean valid(Site site) {
        if (site.state().getBlock() instanceof KilnChamberBlock) {
            var face = site.state().getValue(KilnChamberBlock.FACING);
            var body = site.planned(site.pos().relative(face));
            return body != null && body.getBlock() instanceof CharcoalKilnBlock;
        }
        int mask = ModuleRule.turn(site.note().number(0), site.rotation());
        for (var direction : FACES) {
            var p = site.pos().relative(direction);
            var drum = site.planned(p);
            if (drum == null) drum = PowerCableBlock.loaded(site.level(), p);
            if (drum == null) return false;
            boolean joined = drum.getBlock() instanceof KilnChamberBlock
                    && drum.getValue(KilnChamberBlock.FACING) == direction.getOpposite();
            if (joined != ((mask & ModuleRule.bit(direction)) != 0)) return false;
        }
        return true;
    }
}
