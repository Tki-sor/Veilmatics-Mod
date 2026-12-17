package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// An arm quotes each stroke against real loaded endpoints. Nothing here
/// survives an energy request, a player action, or even one server tick.
/// Coordinates are relative to the centre of the rotary foot, in pixels.
public final class PickerRoute {
    private PickerRoute() {}

    public record Tip(int x, int y, int z) {
        static final Tip HOME = new Tip(0, 11, -5);
        int packed() { return x + 32 | (y + 32) << 6 | (z + 32) << 12; }
        static Tip unpack(int bits) {
            return new Tip((bits & 63) - 32, ((bits >> 6) & 63) - 32, ((bits >> 12) & 63) - 32);
        }
    }

    /// For an open deck the gripper lands on the *actual* stack. Closed
    /// stores and machine mouths are serviced at the edge rather than
    /// clipping into an opaque neighbour. A through-floor jaw uses the hatch.
    static Tip point(Direction side, @Nullable Container store, int slot, boolean belt) {
        if (side.getAxis().isVertical()) return new Tip(0, side == Direction.UP ? 16 : 0, 0);
        if (slot >= 0 && store instanceof TransferTrayEntity tray) {
            Direction near = tray.getBlockState().getValue(TransferTrayBlock.FACE);
            var right = near.getCounterClockWise();
            int across = (slot % 3 - 1) * 4;
            int along = (slot / 3 - 1) * 4;
            return new Tip(side.getStepX() * 16 + right.getStepX() * across + near.getStepX() * along,
                    TransferTrayBlock.surface(tray.getBlockState()) + 2, side.getStepZ() * 16 + right.getStepZ() * across + near.getStepZ() * along);
        }
        int radius = belt ? 12 : 7;
        return new Tip(side.getStepX() * radius, belt ? 6 : 10, side.getStepZ() * radius);
    }

    record Pickup(ItemStack unit, int slot, @Nullable Container shelf, @Nullable TransportBlockEntity belt,
                  Tip from, Tip to) {
        ItemStack lift(ServerLevel level, BlockPos arm) {
            if (belt != null) return belt.pickAtMouth(level, arm, unit);
            if (shelf == null || !matches(shelf.getItem(slot), unit.getItem())) return ItemStack.EMPTY;
            ItemStack actual = shelf.removeItem(slot, 1);
            shelf.setChanged();
            return actual;
        }
    }

    static boolean matches(ItemStack stack, Item pattern) {
        return !stack.isEmpty() && (pattern == Items.AIR || stack.is(pattern))
                && ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance());
    }

    /// An exact pocket may not silently become "any" after replacing the tray.
    static int landing(Container target, int pocket, ItemStack one) {
        if (pocket < 0) return FreightBay.landing(target, one);
        if (!(target instanceof TransferTrayEntity) || pocket >= TransferTrayEntity.SLOTS
                || !target.canPlaceItem(pocket, one)) return -1;
        var present = target.getItem(pocket);
        return present.isEmpty() || ItemStack.isSameItemSameComponents(one, present)
                && present.getCount() < target.getMaxStackSize(one) ? pocket : -1;
    }

    /// The centre of the actual destination, or null if the destination
    /// would reject the item. Offer is a read-only quote unless commit is true.
    static @Nullable Tip offer(ServerLevel level, BlockPos arm, Direction side, int pocket,
                               ItemStack one, boolean commit) {
        var target = arm.relative(side);
        if (!FreightBay.online(level, target) || one.getCount() != 1) return null;
        var end = TransportBlockEntity.present(level, target);
        if (end instanceof AnalyzerEntity lab)
            return pocket < 0 && lab.receive(level, one, commit) ? point(side, null, -1, false) : null;
        if (end instanceof ProcessBuffer machine)
            return pocket < 0 && WorkshopHatch.accepts(level, machine, side.getOpposite(), one, commit)
                    ? point(side, null, -1, false) : null;
        if (end instanceof TransportBlockEntity belt)
            return pocket < 0 && belt.receivePick(level, arm, side, one, commit)
                    ? point(side, null, -1, true) : null;
        if (end instanceof AssemblyBed jig) {
            int cell = jig.receive(level, side.getOpposite(), pocket, one, commit);
            return cell < 0 ? null : point(side, jig, cell, false);
        }
        var store = FreightBay.find(level, target);
        if (store == null) return null;
        int slot = landing(store, pocket, one);
        if (slot < 0) return null;
        Tip tip = point(side, store, slot, false);
        if (commit) {
            store.setItem(slot, one.copyWithCount(1 + store.getItem(slot).getCount()));
            store.setChanged();
        }
        return tip;
    }
}
