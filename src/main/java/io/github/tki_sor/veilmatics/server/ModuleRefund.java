package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleRule.Cost;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/// A whole-bill dry run. Don't spawn items to the floor, change a hand,
/// substitute a named stack or use nested storage to make the bill fit.
final class ModuleRefund {
    private final ItemStack[] old = new ItemStack[36], next = new ItemStack[36];
    private final boolean creative;
    private final boolean fits;

    ModuleRefund(ServerPlayer player, List<Cost> returns) {
        creative = player.hasInfiniteMaterials();
        fits = creative || reserve(player, returns);
    }

    private boolean reserve(ServerPlayer player, List<Cost> returns) {
        var pack = player.getInventory();
        for (int i = 0; i < old.length; i++) {
            old[i] = pack.getItem(i).copy();
            next[i] = old[i];
        }
        for (var row : returns) {
            var clean = row.item().getDefaultInstance();
            int cap = Math.min(clean.getMaxStackSize(), pack.getMaxStackSize());
            int remaining = row.count();
            for (int pass = 0; pass < 2 && remaining > 0; pass++) {
                for (int step = 0; step < next.length && remaining > 0; step++) {
                    int slot = (step + 9) % next.length;
                    var existing = next[slot];
                    if (pass == 0 ? existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, clean)
                            : !existing.isEmpty()) continue;
                    int add = Math.min(remaining, cap - existing.getCount());
                    if (add < 1) continue;
                    next[slot] = clean.copyWithCount(existing.getCount() + add);
                    remaining -= add;
                }
            }
            if (remaining > 0) return false;
        }
        return true;
    }

    boolean fits() { return fits; }

    boolean deliver(ServerPlayer player) {
        if (!fits || creative != player.hasInfiniteMaterials()) return false;
        if (creative) return true;
        var pack = player.getInventory();
        for (int i = 0; i < old.length; i++)
            if (next[i] != old[i] && !ItemStack.matches(old[i], pack.getItem(i))) return false;
        for (int i = 0; i < old.length; i++)
            if (next[i] != old[i]) pack.setItem(i, next[i]);
        pack.setChanged();
        return true;
    }
}
