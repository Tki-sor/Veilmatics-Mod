package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/// Private rope handoff. Terminal ownership moves first, before any
/// observer or adjacent conveyor is notified. Not a general inventory.
abstract class RopePortEntity extends BlockEntity {
    RopePortEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    abstract boolean connected(ServerLevel level);
    abstract int room(ServerLevel level, ItemStack stack);
    abstract ItemStack ready(ServerLevel level);
    abstract void land(ServerLevel level, ItemStack cargo);
    abstract void release(ServerLevel level, int count);
}
