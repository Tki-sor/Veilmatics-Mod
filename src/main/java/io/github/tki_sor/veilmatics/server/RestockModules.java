package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/// Copy the setting and its actual bin together, never the stock or bookings.
final class RestockModules implements ModuleRule {
    @Override public boolean matches(BlockState state) {
        return state.getBlock() instanceof RestockGaugeBlock;
    }

    @Override public BlockState shell(BlockState state) {
        return ModuleRule.keep(state, RestockGaugeBlock.FACING);
    }

    @Override public boolean complete(Source source) {
        var bay = source.pos().relative(source.live().getValue(RestockGaugeBlock.FACING));
        var backing = PowerCableBlock.loaded(source.level(), bay);
        return source.inside(bay) && backing != null && WorksCrateBlock.accepts(backing)
                && TransportBlockEntity.present(source.level(), source.pos()) instanceof RestockGaugeEntity;
    }

    @Override public Note read(Source source) {
        if (!(TransportBlockEntity.present(source.level(), source.pos()) instanceof RestockGaugeEntity meter))
            throw new IllegalArgumentException("Missing restock gauge");
        if (meter.batch() != null) return meter.batch().layout();
        return meter.item() == Items.AIR ? Note.EMPTY
                : new Note(List.of(meter.goal()), List.of(BuiltInRegistries.ITEM.getKey(meter.item())));
    }

    @Override public boolean valid(Site site) {
        var backing = site.planned(site.pos().relative(site.state().getValue(RestockGaugeBlock.FACING)));
        if (backing == null || !WorksCrateBlock.accepts(backing)) return false;
        var note = site.note();
        if (note.equals(Note.EMPTY)) return true;
        if (note.numbers().size() != 1 || note.ids().size() != 1) return RestockSet.read(note) != null;
        int goal = note.numbers().getFirst();
        var part = BuiltInRegistries.ITEM.getOptional(note.ids().getFirst()).orElse(Items.AIR);
        return goal >= 1 && goal <= RestockGaugeEntity.LIMIT && part != Items.AIR
                && CraneManifest.article(part.getDefaultInstance()) == part;
    }

    @Override public boolean install(Site site) {
        if (!(TransportBlockEntity.present(site.level(), site.pos()) instanceof RestockGaugeEntity gauge)
                || gauge.item() != Items.AIR || !valid(site)) return false;
        if (site.note().numbers().size() > 1) {
            var batch = RestockSet.read(site.note());
            if (batch == null) return false;
            gauge.prime(batch);
        } else if (!site.note().ids().isEmpty()) {
            var item = BuiltInRegistries.ITEM.getOptional(site.note().ids().getFirst()).orElseThrow();
            gauge.prime(item, site.note().numbers().getFirst());
        }
        return true;
    }

    @Override public void ready(Site site) {
        if (TransportBlockEntity.present(site.level(), site.pos()) instanceof RestockGaugeEntity gauge)
            gauge.publish(site.level());
    }

    @Override public boolean removable(Source source) {
        var bay = source.pos().relative(source.live().getValue(RestockGaugeBlock.FACING));
        var arrivals = new AssemblyArrivals(bay);
        return source.inside(bay) && arrivals.inspectBin(source.level()) && arrivals.clear();
    }
}
