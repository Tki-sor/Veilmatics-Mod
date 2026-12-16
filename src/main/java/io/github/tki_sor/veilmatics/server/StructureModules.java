package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

/// The drawing buys one physical part per occupied cell. Never stamp a
/// source-side fence connection, live photocell, buried water or lens seam.
final class StructureModules implements ModuleRule {
    @Override
    public boolean matches(BlockState state) {
        return state.is(ContentRegistry.MILL_FLOOR.get()) || state.is(ContentRegistry.BAY_PANEL.get())
                || state.is(ContentRegistry.AZIMUTH_TILE.get())
                || state.is(ContentRegistry.SERVICE_DECK.get()) || state.is(ContentRegistry.GUARD_RAIL.get())
                || state.is(ContentRegistry.PIER_COLUMN.get()) || state.is(ContentRegistry.GALLERY_TRUSS.get())
                || state.is(ContentRegistry.GALLERY_STEPS.get())
                || state.is(ContentRegistry.HERON_LAMP.get())
                || state.is(ContentRegistry.WORK_LAMP.get()) || state.is(ContentRegistry.INSET_LAMP.get());
    }

    /// Plain steelwork and inset lenses have no inventory, order or controller.
    /// A configurable work lamp is deliberately not a blank structural part.
    /// Neither copy water into a refund nor erase a source when lifting a deck.
    @Override public boolean removable(Source source) {
        var state = source.live();
        if (state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        return state.is(ContentRegistry.MILL_FLOOR.get()) || state.is(ContentRegistry.BAY_PANEL.get())
                || state.is(ContentRegistry.AZIMUTH_TILE.get())
                || state.is(ContentRegistry.SERVICE_DECK.get()) || state.is(ContentRegistry.GUARD_RAIL.get())
                || state.is(ContentRegistry.PIER_COLUMN.get()) || state.is(ContentRegistry.GALLERY_TRUSS.get())
                || state.is(ContentRegistry.GALLERY_STEPS.get()) || state.is(ContentRegistry.INSET_LAMP.get());
    }

    @Override
    public BlockState shell(BlockState live) {
        if (live.getBlock() instanceof HeronLampBlock)
            return ModuleRule.keep(live, HeronLampBlock.MOUNT, HeronLampBlock.FACING, HeronLampBlock.AIM);
        if (live.getBlock() instanceof WorkLampBlock)
            return ModuleRule.keep(live, WorkLampBlock.FACING, WorkLampBlock.FOLLOW)
                    .setValue(WorkLampBlock.LIT, false);
        if (live.getBlock() instanceof GalleryStepsBlock) return ModuleRule.keep(live, GalleryStepsBlock.FACING);
        if (live.getBlock() instanceof AzimuthTileBlock)
            return ModuleRule.keep(live, AzimuthTileBlock.FACING, AzimuthTileBlock.INDEX);
        if (live.getBlock() instanceof BayPanelBlock) return ModuleRule.keep(live, BayPanelBlock.CORNER);
        return ModuleRule.keep(live, BlockStateProperties.HORIZONTAL_AXIS);
    }

    @Override
    public BlockState place(Site site) {
        var shell = site.state();
        if (!shell.hasProperty(BlockStateProperties.WATERLOGGED)) return shell;
        return shell.setValue(BlockStateProperties.WATERLOGGED,
                site.level().getFluidState(site.pos()).is(Fluids.WATER));
    }

    @Override
    public void ready(Site site) {
        var level = site.level();
        var pos = site.pos();
        var live = level.getBlockState(pos);
        if (!live.is(site.state().getBlock())) return;

        // Newly copied edges join the *destination* even if the other
        // half of a bracket, fence or light strip lies outside the drawing.
        if (live.getBlock() instanceof HeronLampBlock) {
            HeronLampBlock.arm(level, pos, live);
            return;
        }
        BlockState fitted = live;
        if (live.getBlock() instanceof PierColumnBlock || live.getBlock() instanceof InsetLampBlock
                || live.is(ContentRegistry.GUARD_RAIL.get())) {
            fitted = Block.updateFromNeighbourShapes(live, level, pos);
        }
        if (live.getBlock() instanceof WorkLampBlock) {
            fitted = fitted.setValue(WorkLampBlock.LIT, level.hasNeighborSignal(pos) == live.getValue(WorkLampBlock.FOLLOW));
        }
        if (live != fitted) level.setBlock(pos, fitted, Block.UPDATE_CLIENTS);
    }
}
