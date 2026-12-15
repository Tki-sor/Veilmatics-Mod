package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// 库存入口已核验大箱可用。跨交割比较原版槽序下的两半实体，不比较临时组合容器。
record PairedChest(ChestBlockEntity first, ChestBlockEntity second) {
    static @Nullable PairedChest at(ServerLevel level, BlockPos port, @Nullable Container box) {
        return box instanceof CompoundContainer pair ? at(level, port, level.getBlockState(port), pair) : null;
    }

    static @Nullable PairedChest at(ServerLevel level, BlockPos port, BlockState state, CompoundContainer pair) {
        var near = half(level, port, pair);
        var far = half(level, ChestBlock.getConnectedBlockPos(port, state), pair);
        if (near == null || far == null || near == far) return null;
        return ChestBlock.getBlockType(state) == DoubleBlockCombiner.BlockType.FIRST
                ? new PairedChest(near, far) : new PairedChest(far, near);
    }

    private static @Nullable ChestBlockEntity half(ServerLevel level, BlockPos pos, CompoundContainer pair) {
        return TransportBlockEntity.present(level, pos) instanceof ChestBlockEntity chest
                && chest.getClass() == ChestBlockEntity.class && chest.getLevel() == level
                && chest.getBlockPos().equals(pos) && pair.contains(chest) ? chest : null;
    }

    ChestBlockEntity target(int slot) {
        return slot < first.getContainerSize() ? first : second;
    }

    int localSlot(int slot) {
        return slot % first.getContainerSize();
    }

    boolean canOpenBoth(ServerLevel level, Player viewer) {
        return canOpen(level, viewer, first) && canOpen(level, viewer, second);
    }

    private static boolean canOpen(ServerLevel level, Player viewer, ChestBlockEntity chest) {
        var pos = chest.getBlockPos();
        return viewer.isWithinBlockInteractionRange(pos, 0.0) && level.mayInteract(viewer, pos)
                && !ChestBlock.isChestBlockedAt(level, pos) && chest.canOpen(viewer);
    }
}
