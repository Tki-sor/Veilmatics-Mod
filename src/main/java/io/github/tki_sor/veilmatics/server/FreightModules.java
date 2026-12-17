package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Capture a routing plant, not a box around it: holes are free, but a cut
/// branch or an unintended joint would change the destinations of real goods.
final class FreightModules implements ModuleRule {
    @Override public boolean matches(BlockState state) {
        var b = state.getBlock();
        return b instanceof FreightHubBlock || b instanceof FreightGalleryBlock || b instanceof FreightGateBlock;
    }

    @Override public BlockState shell(BlockState state) {
        return ModuleRule.keep(state, FreightGateBlock.FACING, BlockStateProperties.NORTH,
                BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST);
    }

    @Override public boolean complete(Source source) {
        var view = FreightHubEntity.FORM.read(source.level(), source.pos());
        if (view.status() == PlantShape.Status.EMPTY) return source.live().getBlock() instanceof FreightHubBlock;
        if (!view.active() || view.owner() == null || !source.inside(view.owner())) return false;
        if (source.pos().equals(view.owner())) return view.parts().stream().allMatch(source::inside);
        return !(source.live().getBlock() instanceof FreightGateBlock)
                || TransportBlockEntity.present(source.level(), source.pos()) instanceof FreightGateEntity;
    }

    @Override public boolean removable(Source source) {
        if (source.live().getBlock() instanceof FreightGalleryBlock) return true;
        var at = TransportBlockEntity.present(source.level(), source.pos());
        if (at instanceof FreightGateEntity gate) return gate.pieces() == 0;
        if (!(at instanceof FreightHubEntity hub) || !hub.clearForRemoval()) return false;
        var above = source.pos().above();
        var head = PowerCableBlock.loaded(source.level(), above);
        return head != null && (!(head.getBlock() instanceof RopewayStationBlock) || source.inside(above));
    }

    @Override public Note read(Source source) {
        if (!(source.live().getBlock() instanceof FreightGateBlock)) return Note.EMPTY;
        if (!(TransportBlockEntity.present(source.level(), source.pos()) instanceof FreightGateEntity gate))
            throw new IllegalArgumentException("Missing freight gate");
        return gate.sample() == Items.AIR ? Note.EMPTY
                : new Note(List.of(), List.of(BuiltInRegistries.ITEM.getKey(gate.sample())));
    }

    @Override public int sockets(BlockState state, Note note) {
        return state.getBlock() instanceof FreightGateBlock ? ModuleRule.bit(state.getValue(FreightGateBlock.FACING)) : 0;
    }

    @Override public BlockState place(Site site) {
        var state = site.state();
        if (!(state.getBlock() instanceof FreightGalleryBlock)) return state;
        for (var side : Direction.Plane.HORIZONTAL) {
            var other = site.planned(site.pos().relative(side));
            state = FreightGalleryBlock.meet(state, side, other == null
                    ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : other);
        }
        return state;
    }

    @Override public int conflict(Site site) {
        int seams = 0;
        var state = site.state();
        for (var side : Direction.Plane.HORIZONTAL) {
            var pos = site.pos().relative(side);
            if (site.inside(pos)) continue;
            var near = PowerCableBlock.loaded(site.level(), pos);
            if (near == null || matches(near)
                    && !(state.getBlock() instanceof FreightHubBlock && near.getBlock() instanceof FreightHubBlock)
                    && FreightHubEntity.joint(state, side, near)) seams |= ModuleRule.bit(side);
        }
        return seams;
    }

    @Override public boolean valid(Site site) {
        var note = site.note();
        return note.equals(Note.EMPTY) || site.state().getBlock() instanceof FreightGateBlock && note.numbers().isEmpty()
                && note.ids().size() == 1 && BuiltInRegistries.ITEM.getOptional(note.ids().getFirst()).orElse(Items.AIR) != Items.AIR;
    }

    @Override public boolean install(Site site) {
        if (!(site.state().getBlock() instanceof FreightGateBlock)) return true;
        if (!(TransportBlockEntity.present(site.level(), site.pos()) instanceof FreightGateEntity gate)
                || gate.sample() != Items.AIR || gate.pieces() != 0) return false;
        if (site.note().ids().isEmpty()) return true;
        return gate.calibrate(BuiltInRegistries.ITEM.getOptional(site.note().ids().getFirst()).orElse(Items.AIR));
    }

    @Override public void ready(Site site) {
        FreightHubEntity.changed(site.level(), site.pos());
        if (site.state().getBlock() instanceof FreightGateBlock && !site.note().ids().isEmpty()
                && TransportBlockEntity.present(site.level(), site.pos()) instanceof FreightGateEntity gate)
            gate.publish(site.level());
    }
}
