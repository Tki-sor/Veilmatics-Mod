package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.KitDocketItem.Bill;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// A folded strip costs one sheet per page, not one per stack. It can only
/// unfold into the actual printed Work Orders in a rack with enough space.
/// There is no bill for a normal bench to redeem while the strip is folded.
public record DocketRun(List<Bill> pages) implements TooltipComponent {
    public static final Codec<DocketRun> CODEC = Bill.CODEC.listOf(2, OrderRackEntity.CAPACITY)
            .xmap(DocketRun::new, DocketRun::pages);
    public static final StreamCodec<ByteBuf, DocketRun> STREAM = Bill.STREAM
            .apply(ByteBufCodecs.list(OrderRackEntity.CAPACITY)).map(bills -> {
                if (bills.size() < 2) throw new DecoderException("A print run needs more than one sheet");
                return new DocketRun(bills);
            }, DocketRun::pages);

    public record Stamp(int menuId, DocketRun run, List<Item> supplied) implements CustomPacketPayload {
        public Stamp { supplied = List.copyOf(supplied); }
        static final Type<Stamp> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "print_run"));
        @Override public Type<Stamp> type() { return TYPE; }
    }

    public DocketRun {
        pages = List.copyOf(pages);
        if (pages.size() < 2 || pages.size() > OrderRackEntity.CAPACITY)
            throw new IllegalArgumentException("Invalid paper count");
    }

    public Bill order() { return pages.getLast(); }

    ItemStack folded() {
        var roll = new ItemStack(ContentRegistry.SITE_DOCKET.get());
        roll.set(ContentRegistry.PRINT_RUN.get(), this);
        return roll;
    }

    ItemStack open(int index) {
        var note = KitDocketItem.issue(pages.get(index));
        // Individual pages carry just their own bill and a small position
        // mark. None can regenerate the strip, even after being renamed.
        note.set(ContentRegistry.RUN_PAGE.get(), (pages.size() - 1) * 4 + index);
        return note;
    }

    public enum Problem { EMPTY, UNKNOWN, SIMPLE, LARGE, DEEP }
    public record Plan(@Nullable DocketRun run, @Nullable Problem problem) {
        private static Plan fail(Problem why) { return new Plan(null, why); }
    }

    /// Use the exact cuts quoted by the server for these materials. Combine
    /// demand before rounding to whole batches, including otherwise shared
    /// parts. A tag (e.g. planks) remains a choice, never another order.
    public static Plan plan(KitQuote quote, @Nullable Inventory inventory, int focus) {
        return plan(quote, inventory, focus, Set.of());
    }

    /// A factory may already have a specialized line for one of the
    /// intermediate products. That item becomes a raw input at every level,
    /// never a credit for owning it or an instruction to create free stock.
    public static Plan plan(KitQuote quote, @Nullable Inventory inventory, int focus, Set<Item> supplied) {
        var products = new ArrayList<KitOrder>();
        var need = new HashMap<Item, BigInteger>();
        for (int i = 0; i < quote.bill().rows().size(); i++) {
            var line = quote.bill().rows().get(i);
            if (focus >= 0 && line.catalogIndex() != focus) continue;
            int amount = inventory == null ? line.target() : Math.max(0, line.target() - line.count(inventory));
            if (amount == 0) continue;
            var formula = quote.formulas().get(i);
            if (formula.yield() == 0) return Plan.fail(Problem.UNKNOWN);
            // Pin the quoted standard die, too. An earlier order may leave
            // the same product on the table with another industrial die.
            int mark = line.tool();
            if (mark == 0 && line.hasDrawings()) mark = DieMark.forItem(line.item()).getFirst().code();
            products.add(new KitOrder(line.item(), amount, mark));
            add(need, formula.input(), BigInteger.valueOf(Math.ceilDiv(amount, formula.yield())));
        }
        if (products.isEmpty()) return Plan.fail(Problem.EMPTY);

        var pieces = new HashMap<Item, KitOrder>();
        for (var die : quote.tools()) {
            var amount = need.remove(die.product());
            if (amount == null || supplied.contains(die.product())) continue;
            var lot = BigInteger.valueOf(die.yield());
            var batches = amount.subtract(BigInteger.ONE).divide(lot).add(BigInteger.ONE);
            var output = batches.multiply(lot);
            if (output.compareTo(BigInteger.valueOf(KitOrder.AMOUNT)) > 0) return Plan.fail(Problem.LARGE);
            var part = new KitOrder(die.product(), output.intValueExact(), die.tool());
            if (part.catalogIndex() < 0) return Plan.fail(Problem.UNKNOWN);
            pieces.put(die.product(), part);
            add(need, die.blanks(), batches);
        }
        if (pieces.isEmpty()) return Plan.fail(Problem.SIMPLE);

        // The wire format sorts by decreasing tool rank; visit it in reverse.
        // Independent cuts can share one paper, but no order may need a part
        // that is due later on the same paper (bill rows use catalog order).
        var depth = new HashMap<Item, Integer>();
        var layers = new ArrayList<List<KitOrder>>();
        for (var die : quote.tools().reversed()) {
            var row = pieces.get(die.product());
            if (row == null) continue;
            int first = 0;
            for (var blank : die.blanks()) if (blank.alternatives().size() == 1)
                first = Math.max(first, depth.getOrDefault(blank.alternatives().getFirst(), -1) + 1);
            while (first < layers.size() && layers.get(first).size() >= KitOrder.LINES) first++;
            if (first >= OrderRackEntity.CAPACITY - 1) return Plan.fail(Problem.DEEP);
            if (first == layers.size()) layers.add(new ArrayList<>());
            layers.get(first).add(row);
            depth.put(row.item(), first);
        }
        var pages = new ArrayList<Bill>();
        for (var layer : layers) {
            layer.sort(Comparator.comparingInt(KitOrder::catalogIndex));
            pages.add(new Bill(layer));
        }
        pages.add(new Bill(products));
        return new Plan(new DocketRun(pages), null);
    }

    private static void add(Map<Item, BigInteger> need, List<KitQuote.Choice> inputs, BigInteger batches) {
        for (var blank : inputs) if (blank.alternatives().size() == 1)
            need.merge(blank.alternatives().getFirst(), batches, BigInteger::add);
    }

    static Component name(int number, int count, Bill bill) {
        var first = bill.rows().getFirst().item().getDefaultInstance().getHoverName();
        var content = bill.rows().size() == 1 ? first
                : Component.translatable("screen.veilmatics.kit.run.more", first, bill.rows().size() - 1);
        return number == 0 ? Component.translatable("screen.veilmatics.kit.run.strip", count, content)
                : Component.translatable("screen.veilmatics.kit.run.page", number, count, content);
    }

    /// Whether one folded strip can be paid for with plain paper.
    public boolean fits(Inventory inventory, boolean creative) {
        return PaperCopy.find(inventory, pages.size(), creative) != null;
    }
}
