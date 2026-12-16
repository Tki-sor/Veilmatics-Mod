package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.model.data.ModelData;
import net.neoforged.neoforge.model.data.ModelProperty;
import org.jspecify.annotations.Nullable;

/// Chunk compilers see a snapshot, never a live machine or its inventory.
/// Sixteen shared masks cover the horizontal outlets, including two on
/// the same face. Cutting a new opening is independent of sending a piece.
public final class BeltFeed {
    private static final ModelProperty<Integer> PORTS = new ModelProperty<>();
    private static final ModelData[] LAYOUTS = new ModelData[16];
    static {
        LAYOUTS[0] = ModelData.EMPTY;
        for (int i = 1; i < LAYOUTS.length; i++) LAYOUTS[i] = ModelData.of(PORTS, i);
    }

    private BeltFeed() {}

    private static int bit(@Nullable Direction side) {
        return side == null || side.getAxis().isVertical() ? 0 : 1 << side.get2DDataValue();
    }

    static ModelData of(@Nullable Direction first, @Nullable Direction second) {
        return LAYOUTS[bit(first) | bit(second)];
    }

    public static boolean pointsTo(BlockGetter world, BlockPos source, Direction side) {
        Integer mask = world.getModelData(source).get(PORTS);
        return mask != null && (mask & bit(side)) != 0;
    }

    static void refresh(BlockEntity source, ModelData before) {
        var level = source.getLevel();
        if (level == null || !level.isClientSide() || source.isRemoved() || before == source.getModelData()) return;
        source.requestModelDataUpdate();
        var state = source.getBlockState();
        level.sendBlockUpdated(source.getBlockPos(), state, state, Block.UPDATE_CLIENTS);
    }
}
