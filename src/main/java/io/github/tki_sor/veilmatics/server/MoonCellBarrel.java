package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import org.jspecify.annotations.Nullable;

/// 单桶只收两种普通月晶匣。回匣优先合堆，也可以在只剩一只的原槽交换。
record MoonCellBarrel(String phase, int from, int to, @Nullable Runnable exchange) {
    private MoonCellBarrel(String phase) { this(phase, -1, -1, null); }

    static MoonCellBarrel plan(ServerLevel level, BlockPos pos, Container box) {
        return plan(level, pos, box, ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance(),
                ContentRegistry.MOON_CELL.get().getDefaultInstance());
    }

    static MoonCellBarrel charge(ServerLevel level, BlockPos pos, Container box) {
        return plan(level, pos, box, ContentRegistry.MOON_CELL.get().getDefaultInstance(),
                ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
    }

    static boolean chargingPort(ServerLevel level, BlockPos rear, BlockPos outlet) {
        if (!PowerCableBlock.activePosition(level, outlet) || !level.getBlockState(outlet).isAir()) return false;
        return TransportBlockEntity.lockedChute(level, rear.below(), ContentRegistry.CHARGED_MOON_CELL.get());
    }

    private static MoonCellBarrel plan(ServerLevel level, BlockPos pos, Container box, ItemStack take, ItemStack give) {
        if (!(box instanceof BarrelBlockEntity barrel) || !barrel.getBlockState().is(Blocks.BARREL)
                || barrel.getClass() != BarrelBlockEntity.class
                || barrel.getLevel() != level || !pos.equals(barrel.getBlockPos())) return new MoonCellBarrel("cell_barrel");

        int supply = -1, merge = -1, free = -1;
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            ItemStack stack = barrel.getItem(i);
            if (stack.isEmpty()) {
                if (free < 0) free = i;
            } else if (ItemStack.isSameItemSameComponents(stack, take)) {
                if (supply < 0 || stack.getCount() == 1) supply = i;
            } else if (ItemStack.isSameItemSameComponents(stack, give)) {
                if (merge < 0 && stack.getCount() < barrel.getMaxStackSize(stack)) merge = i;
            } else return new MoonCellBarrel("cell_barrel");
        }
        if (supply < 0) return new MoonCellBarrel("cell_barrel_wait");
        int from = supply;
        ItemStack source = barrel.getItem(from);
        int to = merge >= 0 ? merge : source.getCount() == 1 ? from : free;
        if (to < 0) return new MoonCellBarrel("cell_barrel_full");
        var returned = merge >= 0 ? give.copyWithCount(barrel.getItem(merge).getCount() + 1) : give;
        return new MoonCellBarrel("cell_barrel_ready", from, to, () -> {
            if (from != to) {
                if (source.getCount() == 1) barrel.removeItemNoUpdate(from);
                else source.shrink(1);
            }
            barrel.setItem(to, returned);
        });
    }
}
