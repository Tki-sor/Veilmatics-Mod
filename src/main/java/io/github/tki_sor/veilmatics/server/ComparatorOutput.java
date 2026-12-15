package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class ComparatorOutput {
    private ComparatorOutput() {}

    static void update(ServerLevel level, BlockPos pos, Block source) {
        if (canNotify(level, pos)) level.updateNeighbourForOutputSignal(pos, source);
    }

    /// 运输占用已经变化。周界不完整时，只通知能安全直接读取本段的原版比较器。
    static void updateTransport(ServerLevel level, BlockPos pos, Block source) {
        if (canNotify(level, pos)) {
            level.updateNeighbourForOutputSignal(pos, source);
            return;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var adjacent = pos.relative(side);
            var state = PowerCableBlock.loaded(level, adjacent);
            Direction input = side.getOpposite();
            if (state != null && state.is(Blocks.COMPARATOR)
                    && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == input
                    && level.isAreaLoaded(adjacent, 2)
                    && state.handlesAnalogSignal(level, pos, input, false)) {
                level.neighborChanged(state, adjacent, source, null, false);
            }
        }
    }

    /// 原版大箱的 setChanged 会通知两半。调用方已确认当前库存是完整配对的实体。
    static boolean canMarkChanged(ServerLevel level, BlockPos port, Container box) {
        if (!canNotify(level, port)) return false;
        if (!(box instanceof CompoundContainer)) return true;
        var state = PowerCableBlock.loaded(level, port);
        return state != null && TransportBlockEntity.paired(state)
                && canNotify(level, ChestBlock.getConnectedBlockPos(port, state));
    }

    /// 原版双箱已按左右两半排好槽，setItem 只通知写入的那一半。
    static boolean canSetItem(ServerLevel level, BlockPos port, Container box, int slot) {
        if (!(box instanceof CompoundContainer)) return canNotify(level, port);
        var state = PowerCableBlock.loaded(level, port);
        if (state == null || !TransportBlockEntity.paired(state)) return false;
        boolean first = ChestBlock.getBlockType(state) == DoubleBlockCombiner.BlockType.FIRST;
        boolean firstSlot = slot < box.getContainerSize() / 2;
        return canNotify(level, first == firstSlot ? port : ChestBlock.getConnectedBlockPos(port, state));
    }

    /// 原生通知会跳过未加载的相邻格，但透过导体查第二格时不再判断区块。
    static boolean canNotify(ServerLevel level, BlockPos pos) {
        int x = pos.getX() & 15;
        int z = pos.getZ() & 15;
        if (x >= 2 && x <= 13 && z >= 2 && z <= 13) return true;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (level.isLoaded(pos.relative(side, 2))) continue;
            BlockPos near = pos.relative(side);
            if (!level.isLoaded(near)) continue;
            var state = PowerCableBlock.loaded(level, near);
            if (state == null) return false;
            if (!state.handlesAnalogSignal(level, pos, side.getOpposite(), false)
                    && state.isRedstoneConductor(level, near)) return false;
        }
        return true;
    }
}
