package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import org.jspecify.annotations.Nullable;

/// 顶箱按偏好选煤或木炭，炉底按原版槽面取料。
final class FurnaceFuelPort {
    private FurnaceFuelPort() {}

    static @Nullable FurnaceBlockEntity above(ServerLevel level, BlockPos receiver) {
        var top = receiver.above();
        if (!PowerCableBlock.activePosition(level, top)
                || !(TransportBlockEntity.present(level, top) instanceof FurnaceBlockEntity furnace)
                || furnace.getClass() != FurnaceBlockEntity.class || furnace.getLevel() != level
                || !furnace.getBlockPos().equals(top) || furnace.getBlockState() != level.getBlockState(top)
                || !TransportBlockEntity.furnacePort(furnace)) return null;
        return furnace;
    }

    static boolean ordinary(ItemStack item) {
        return (item.is(Items.COAL) || item.is(Items.CHARCOAL)) && item.getComponentsPatch().isEmpty();
    }

    static @Nullable SlotChange fromBox(@Nullable Container box, Item preferred) {
        if (box == null) return null;
        var first = preferred.getDefaultInstance();
        var other = (preferred == Items.CHARCOAL ? Items.COAL : Items.CHARCOAL).getDefaultInstance();
        int fallback = -1;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            var stack = box.getItem(slot);
            if (ItemStack.isSameItemSameComponents(stack, first)) return takeOne(box, slot);
            if (fallback < 0 && ItemStack.isSameItemSameComponents(stack, other)) fallback = slot;
        }
        return fallback < 0 ? null : takeOne(box, fallback);
    }

    static boolean available(FurnaceBlockEntity furnace) {
        int result = AbstractFurnaceMenu.RESULT_SLOT;
        var item = furnace.getItem(result);
        return !item.isEmpty() && ordinary(item) && canTakeBelow(furnace, result, item);
    }

    static boolean canTakeBelow(AbstractFurnaceBlockEntity furnace, int selected, ItemStack item) {
        for (int slot : furnace.getSlotsForFace(Direction.DOWN)) {
            if (slot == selected) return furnace.canTakeItemThroughFace(slot, item, Direction.DOWN);
        }
        return false;
    }

    /// 顶炉成品交割时顺退一只空桶。调用方已确认炉和配料，整批落槽后再通知炉与下桶。
    static @Nullable BarrelBlockEntity returnBucketSilently(ServerLevel level, BlockPos receiver,
                                                            AbstractFurnaceBlockEntity furnace) {
        int slot = AbstractFurnaceMenu.FUEL_SLOT;
        var spent = furnace.getItem(slot);
        if (spent.getCount() != 1 || !spent.is(Items.BUCKET) || !spent.getComponentsPatch().isEmpty()
                || !canTakeBelow(furnace, slot, spent)) return null;

        var below = receiver.below();
        if (!TransportBlockEntity.available(level, below)) return null;
        var state = level.getBlockState(below);
        if (!state.is(Blocks.BARREL) || !TransportBlockEntity.lockedChute(level, below.below(), Items.BUCKET)
                || !(MechanicalPressBlock.inventoryAtActivePort(level, below, state) instanceof BarrelBlockEntity box)
                || box.getClass() != BarrelBlockEntity.class || box.getLevel() != level
                || !box.getBlockPos().equals(below)) return null;
        var output = MechanicalPressBlock.bucketSpace(box);
        if (output == null || !box.canPlaceItem(output.slot(), spent) || !output.canSetItem(level, below)) return null;
        if (furnace.removeItemNoUpdate(slot).isEmpty()) return null;
        box.setItem(output.slot(), output.replacement(), true);
        return box;
    }

    static @Nullable SlotChange reserve(@Nullable FurnaceBlockEntity furnace) {
        if (furnace == null || !available(furnace)) return null;
        return takeOne(furnace, AbstractFurnaceMenu.RESULT_SLOT);
    }

    private static SlotChange takeOne(Container box, int slot) {
        var stack = box.getItem(slot);
        return new SlotChange(box, slot, stack.copyWithCount(stack.getCount() - 1));
    }

    /// 双木桶点火先静默扣一份燃料，两端写完再依次通知后桶和顶桶。
    static void applyInputs(@Nullable SlotChange fuel, @Nullable SlotChange feed) {
        if (fuel != null && feed != null && fuel.box() != feed.box()
                && fuel.box().getClass() == BarrelBlockEntity.class
                && feed.box().getClass() == BarrelBlockEntity.class) {
            fuel.exchangeOne(feed);
            return;
        }
        if (feed != null) feed.apply();
        if (fuel != null) fuel.apply();
    }

    static boolean confirmed(ServerLevel level, BlockPos receiver, FurnaceBlockEntity source) {
        return above(level, receiver) == source && available(source);
    }
}
