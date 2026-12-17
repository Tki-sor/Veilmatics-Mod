package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/// The die and its bed form one production bay. A blueprint keeps only
/// the source pattern and cadence, not energy credit or a passing part.
final class CasingModules implements ModuleRule {
    @Override public boolean matches(BlockState state) {
        return state.getBlock() instanceof CasingPressBlock;
    }

    @Override public BlockState shell(BlockState state) {
        return ModuleRule.keep(state, CasingPressBlock.FACING);
    }

    @Override public boolean complete(Source source) {
        var bed = source.pos().below();
        return source.inside(bed) && CasingPressBlock.fits(source.live(), PowerCableBlock.loaded(source.level(), bed))
                && TransportBlockEntity.present(source.level(), source.pos()) instanceof CasingDie;
    }

    @Override public boolean removable(Source source) {
        return complete(source) && TransportBlockEntity.present(source.level(), source.pos()) instanceof CasingDie die
                && die.joules() == 0 && TransportBlockEntity.present(source.level(), source.pos().below()) instanceof TransportBlockEntity belt
                && !belt.loadedTray();
    }

    @Override public Note read(Source source) {
        if (!(TransportBlockEntity.present(source.level(), source.pos()) instanceof CasingDie die))
            throw new IllegalArgumentException("Missing casing press");
        int fast = source.level().getBlockState(source.pos().below()).getValue(TransportBlock.UPGRADED) ? 1 : 0;
        return die.source() == Items.AIR ? Note.of(fast)
                : new Note(List.of(fast), List.of(BuiltInRegistries.ITEM.getKey(die.source())));
    }

    private static Item blank(Note note) {
        return note.ids().size() == 1 ? BuiltInRegistries.ITEM.getOptional(note.ids().getFirst()).orElse(Items.AIR) : Items.AIR;
    }

    static Item target(Note note) {
        var other = PowerProbeItem.alternateCasing(blank(note).getDefaultInstance());
        return other == null ? Items.AIR : other;
    }

    @Override public boolean valid(Site site) {
        var bed = site.planned(site.pos().below());
        var note = site.note();
        return bed != null && CasingPressBlock.fits(site.state(), bed) && note.numbers().size() == 1
                && note.number(0) == (bed.getValue(TransportBlock.UPGRADED) ? 1 : 0)
                && (note.ids().isEmpty() || target(note) != Items.AIR);
    }

    @Override public int sockets(BlockState shell, Note note) { return 63; }

    @Override public boolean install(Site site) {
        if (!valid(site) || !(TransportBlockEntity.present(site.level(), site.pos()) instanceof CasingDie die)
                || die.source() != Items.AIR || die.joules() != 0) return false;
        die.select(blank(site.note()));
        return true;
    }

    @Override public void ready(Site site) {
        if (TransportBlockEntity.present(site.level(), site.pos()) instanceof CasingDie die)
            die.publish(site.level());
    }
}
