package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// One short, physical stock line, never a cost graph. Only one-piece,
/// one-exit operations qualify. Their settings live for a single offer;
/// changing a tool or picking up a blank changes the next quote.
final class StockPass {
    static final StockPass DIRECT = new StockPass();

    private final @Nullable StockPass parent;
    private final @Nullable BlockState rollers;
    private final Item blank, product;
    private final boolean paused;

    private StockPass() {
        parent = null;
        rollers = null;
        blank = product = Items.AIR;
        paused = false;
    }

    private StockPass(StockPass parent, @Nullable BlockState rollers, Item blank, Item product, boolean held) {
        this.parent = parent;
        this.rollers = rollers;
        this.blank = blank;
        this.product = product;
        paused = held || parent.paused;
    }

    boolean paused() { return paused; }

    /// In either direction the caller is bounded by the physical belt
    /// reach. A selector or a missing die breaks the one-to-one guarantee.
    @Nullable StockPass add(ServerLevel level, BlockPos at, BlockState head, boolean ordering) {
        var pos = at.above();
        if (ordering && !level.isAreaLoaded(pos, 1)) return null;
        boolean held = ordering && level.hasNeighborSignal(pos);
        if (head.getBlock() instanceof RollStandBlock)
            return new StockPass(this, head, Items.AIR, Items.AIR, held);
        if (head.getBlock() instanceof CasingPressBlock
                && TransportBlockEntity.present(level, pos) instanceof CasingDie die && !die.isRemoved()
                && die.source() != Items.AIR && die.result() != Items.AIR
                && (!ordering || Manufacturing.missing(level, die.result()) == null))
            return new StockPass(this, null, die.source(), die.result(), held);
        return null;
    }

    private Item apply(Item item, boolean reserved) {
        if (rollers == null) return !reserved && item == blank ? product : item;
        var formed = RollStandBlock.product(rollers, item);
        return formed == null ? item : formed;
    }

    /// Seen from the feeder, the latest step is nearest the finished bin.
    Item offer(Item raw) {
        return parent == null ? raw : apply(parent.offer(raw), false);
    }

    /// Name a useful missing input, not a plate the line can make itself.
    /// Actual selection always runs forwards over the available stock.
    Item input(Item output) {
        if (parent == null) return output;
        if (rollers == null) return parent.input(output == product ? blank : output);
        Item iron = rollers.getValue(RollStandBlock.FINISH) ? ContentRegistry.IRON_BLANK.get() : Items.IRON_INGOT;
        if (RollStandBlock.product(rollers, iron) == output) return parent.input(iron);
        if (RollStandBlock.product(rollers, Items.COPPER_INGOT) == output) return parent.input(Items.COPPER_INGOT);
        return parent.input(output);
    }

    /// The reverse walk starts at the bin. Count a workpiece once, using
    /// only the heads *still ahead* of it, never an upstream operation.
    Item arriving(Item current, boolean reserved) {
        for (StockPass p = this; p.parent != null; p = p.parent)
            current = p.apply(current, reserved);
        return current;
    }
}
