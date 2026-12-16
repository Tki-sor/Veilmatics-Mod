package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import org.jspecify.annotations.Nullable;

/// Machine-side warehouse access. No forced chunk loads, no random loot,
/// no access to locked stock and no implicit automation of unrelated machines.
final class FreightBay {
    private static final int NO_SLOT = -1;

    private FreightBay() {}

    static boolean online(ServerLevel level, BlockPos pos) {
        return TransportBlockEntity.available(level, pos) && ComparatorOutput.canNotify(level, pos);
    }

    static @Nullable Container find(ServerLevel level, BlockPos pos) {
        if (!online(level, pos)) return null;
        var state = level.getBlockState(pos);
        var target = TransportBlockEntity.present(level, pos);
        if (target instanceof WeighPanEntity pan) return pan.active(level) ? pan : null;
        if (target instanceof BaseContainerBlockEntity box && target.getBlockState() == state
                && pos.equals(box.getBlockPos()) && box.getLevel() == level && !box.isLocked()) {
            if (box instanceof PalletRackEntity && state.is(ContentRegistry.PALLET_RACK.get())) return box;
            if (WorksCrateBlock.dock(state) && TransportBlockEntity.storage(level, target) == box) return box;
        }
        return null;
    }

    static int capacity(Container end, ItemStack sample) {
        int free = 0;
        for (int i = 0; i < end.getContainerSize(); i++) {
            var stored = end.getItem(i);
            if (stored.isEmpty() && end.canPlaceItem(i, sample)) return end.getMaxStackSize(sample);
            if (ItemStack.isSameItemSameComponents(stored, sample) && end.canPlaceItem(i, sample))
                free = Math.max(free, end.getMaxStackSize(sample) - stored.getCount());
        }
        return free;
    }

    static int landing(Container destination, ItemStack parcel) {
        int free = NO_SLOT;
        for (int i = 0; i < destination.getContainerSize(); i++) {
            if (!destination.canPlaceItem(i, parcel)) continue;
            var current = destination.getItem(i);
            if (current.getCount() + parcel.getCount() > destination.getMaxStackSize(parcel)) continue;
            if (current.isEmpty()) {
                if (free == NO_SLOT) free = i;
            } else if (ItemStack.isSameItemSameComponents(parcel, current)) return i;
        }
        return free;
    }
}
