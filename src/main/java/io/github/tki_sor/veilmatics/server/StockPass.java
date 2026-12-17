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
    private final @Nullable BlockState processor;
    private final Item blank, product;
    private final boolean paused;

    private StockPass() {
        parent = null;
        processor = null;
        blank = product = Items.AIR;
        paused = false;
    }

    private StockPass(StockPass parent, @Nullable BlockState processor, Item blank, Item product, boolean held) {
        this.parent = parent;
        this.processor = processor;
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

    StockPass alloy(BlockState furnace, boolean held) {
        return new StockPass(this, furnace, ContentRegistry.IRON_PLATE.get(), ContentRegistry.STEEL_PLATE.get(), held);
    }

    private Item apply(Item item, boolean reserved) {
        if (processor == null) return !reserved && item == blank ? product : item;
        // Belts allow unrelated cargo past a raised die. A furnace does
        // not: its fuel and coolant slots are never part of a plate order.
        if (processor.getBlock() instanceof AlloyFurnaceBlock) return item == blank ? product : Items.AIR;
        var formed = RollStandBlock.product(processor, item);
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
        if (processor == null || processor.getBlock() instanceof AlloyFurnaceBlock)
            return parent.input(output == product ? blank : output);
        Item iron = processor.getValue(RollStandBlock.FINISH) ? ContentRegistry.IRON_BLANK.get() : Items.IRON_INGOT;
        if (RollStandBlock.product(processor, iron) == output) return parent.input(iron);
        if (RollStandBlock.product(processor, Items.COPPER_INGOT) == output) return parent.input(Items.COPPER_INGOT);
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
