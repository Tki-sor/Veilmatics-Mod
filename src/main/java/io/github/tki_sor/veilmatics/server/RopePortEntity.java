package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

    /// Snapshot the lane before the two stations exchange carriers. No
    /// neighbouring block access or mutable lane lookup when rendering.
    final int arrivalLane(ServerLevel server, Direction forward) {
        if (!(TransportBlockEntity.present(server, worldPosition.above()) instanceof RopewayStationEntity station))
            return 0;
        var side = station.otherLane() ? station.face().getCounterClockWise() : station.face().getClockWise();
        return relativeLane(forward, side);
    }

    static int relativeLane(Direction forward, Direction side) {
        return side == forward ? 1 : side == forward.getClockWise() ? 2 : side == forward.getOpposite() ? 3 : 4;
    }

    abstract boolean connected(ServerLevel level);
    abstract int room(ServerLevel level, ItemStack stack);
    abstract ItemStack ready(ServerLevel level);
    abstract void land(ServerLevel level, ItemStack cargo);
    abstract void release(ServerLevel level, int count);
}
