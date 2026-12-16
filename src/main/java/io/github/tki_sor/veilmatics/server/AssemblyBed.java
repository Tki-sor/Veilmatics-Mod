package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A real work surface, never a bulk warehouse. Arms, demand feeders
/// and conveyors share one admission test and the same pocket ordering.
abstract class AssemblyBed extends TransferTrayEntity implements WorldlyContainer {
    private static final int[] CLOSED = {};

    AssemblyBed(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    record Feed(JigPattern die, int cycles) {}
    abstract @Nullable Feed intake(ServerLevel server);
    boolean accepts(ServerLevel server, Direction face) { return true; }

    // A passive hopper must never pull the input grid back out through
    // the discharge port. Operators can still use all nine real positions.
    @Override public int[] getSlotsForFace(Direction face) { return CLOSED; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction face) { return false; }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack item, Direction face) { return false; }

    /// One tie-break for an actual insertion and for a feeder's trial
    /// replay. Never let the prediction differ from the hand-off rule.
    private int pocket(JigPattern die, ItemStack @Nullable [] view, int chosen, ItemStack one, int cycles) {
        int slot = -1, least = Math.min(cycles, one.getMaxStackSize());
        for (int i = 0; i < SLOTS; i++) {
            if (chosen >= 0 && i != chosen || !die.fits(i, one)) continue;
            var old = view == null ? getItem(i) : view[i];
            if (old.getCount() >= least || !old.isEmpty() && !ItemStack.isSameItemSameComponents(old, one)) continue;
            least = old.getCount();
            slot = i;
        }
        return slot;
    }

    /// Trained arms address one exact pocket. Untrained arms and belts
    /// fill the least-stocked compatible pocket first (C–P–C, not C×64).
    int receive(ServerLevel server, Direction face, int chosen, ItemStack one, boolean commit) {
        if (chosen >= SLOTS || one.getCount() != 1 || !one.getComponentsPatch().isEmpty()
                || !active(server) || !accepts(server, face)) return -1;
        var feed = intake(server);
        if (feed == null) return -1;
        int slot = pocket(feed.die(), null, chosen, one, feed.cycles());
        if (commit && slot >= 0) {
            setItem(slot, one.copyWithCount(getItem(slot).getCount() + 1));
            setChanged();
        }
        return slot;
    }

    /// A single physical supply lane, listed from throat to die. Predict
    /// the part that will land after the pieces already travelling on it.
    /// No material, machine time or recipe progress changes during planning.
    DemandFeederEntity.Pull request(ServerLevel server, List<ItemStack> traffic, int depth, Container store, int cursor) {
        if (!active(server) || server.hasNeighborSignal(worldPosition)) return DemandFeederEntity.Pull.IDLE;
        var feed = intake(server);
        if (feed == null) return DemandFeederEntity.Pull.IDLE;
        var die = feed.die();
        int cycles = feed.cycles();
        if (cycles == 0) return DemandFeederEntity.Pull.READY;
        var view = new ItemStack[SLOTS];
        for (int i = 0; i < SLOTS; i++) view[i] = getItem(i);
        for (var one : traffic.reversed()) {
            if (one.getCount() != 1 || !one.getComponentsPatch().isEmpty()) return DemandFeederEntity.Pull.STRAY;
            int to = pocket(die, view, -1, one, cycles);
            if (to < 0) return DemandFeederEntity.Pull.STRAY;
            view[to] = one.copyWithCount(view[to].getCount() + 1);
        }

        // Prefer an entire first set before a second, even when the
        // warehouse sorts items by type. Equal choices rotate by source.
        int max = Math.min(cycles, depth);
        int low = max, chosen = -1, seat = -1;
        int slots = store.getContainerSize();
        for (int n = 0; n < slots; n++) {
            int i = (cursor + n) % slots;
            var stack = store.getItem(i);
            if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) continue;
            int to = pocket(die, view, -1, stack.copyWithCount(1), low);
            if (to < 0) continue;
            chosen = i;
            seat = to;
            low = view[to].getCount();
            if (low == 0) break;
        }
        if (chosen >= 0) return DemandFeederEntity.Pull.pick(chosen, store.getItem(chosen).getItem(), seat);
        for (int i = 0; i < SLOTS; i++) {
            if (die.icon(i) == Items.AIR) continue;
            var sample = view[i].isEmpty() ? die.icon(i) : view[i].getItem();
            if (view[i].getCount() < Math.min(max, sample.getDefaultInstance().getMaxStackSize()))
                return DemandFeederEntity.Pull.shortage(sample, i);
        }
        return DemandFeederEntity.Pull.READY;
    }
}
