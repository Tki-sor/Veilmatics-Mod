package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.KilnCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A locked charge is neither a recipe sample nor another copy of the
/// input tray. Removed mid-fire, it yields the actual timber, never fuel.
final class KilnCharge {
    final Item[] timber;
    final int sockets;
    final boolean recovered;
    int elapsed;

    KilnCharge(Item[] timber, int sockets, boolean recovered) {
        this.timber = timber;
        this.sockets = sockets;
        this.recovered = recovered;
    }

    int stage() { return KilnCycle.stage(elapsed, sockets, recovered); }

    void drop(ServerLevel world, BlockPos pos) {
        if (elapsed == KilnCycle.TICKS) Block.popResource(world, pos, new ItemStack(Items.CHARCOAL, timber.length));
        else for (var log : timber) Block.popResource(world, pos, new ItemStack(log));
    }

    void save(ValueOutput out) {
        out.putInt("kiln_stage", stage());
        for (int i = 0; i < timber.length; i++)
            out.store("kiln_log_" + i, ItemStack.CODEC, new ItemStack(timber[i]));
    }

    static @Nullable KilnCharge restore(ValueInput in) {
        int stage = in.getIntOr("kiln_stage", -1);
        if (stage < 0) return null;
        int sockets = KilnCycle.sockets(stage);
        var timber = new Item[1 + Integer.bitCount(sockets)];
        for (int i = 0; i < timber.length; i++) {
            var log = in.read("kiln_log_" + i, ItemStack.CODEC).orElse(ItemStack.EMPTY);
            if (log.isEmpty() || log.getCount() != 1 || !log.getComponentsPatch().isEmpty()) return null;
            timber[i] = log.getItem();
        }
        var loaded = new KilnCharge(timber, sockets, KilnCycle.recovered(stage));
        loaded.elapsed = Math.min(KilnCycle.elapsed(stage), KilnCycle.TICKS);
        return loaded;
    }
}
