package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// A parts tray, not a general inventory. A row is just a registered plant
/// component number and a positive count; nested items cannot enter a case.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SiteCaseItem extends Item {
    public static final int LIMIT = 64;
    public static final String KEY = "screen.veilmatics.site_case.";

    public record Contents(KitDocketItem.Bill stock) implements TooltipComponent {
        public Contents {
            // A case describes its physical contents, not their production history.
            if (!valid(stock)) throw new IllegalArgumentException("Invalid parts tray");
        }

        private static boolean valid(KitDocketItem.Bill stock) {
            if (stock.total() > LIMIT) return false;
            for (var row : stock.rows()) if (row.tool() != 0) return false;
            return true;
        }

        public int size() { return stock.total(); }

        private static Contents network(KitDocketItem.Bill bill) {
            if (!valid(bill)) throw new DecoderException("Invalid site case");
            return new Contents(bill);
        }

        public static final Codec<Contents> CODEC = KitDocketItem.Bill.CODEC.comapFlatMap(
                bill -> !valid(bill) ? DataResult.error(() -> "Invalid site case")
                        : DataResult.success(new Contents(bill)), Contents::stock);
        public static final StreamCodec<ByteBuf, Contents> STREAM =
                KitDocketItem.Bill.STREAM.map(Contents::network, Contents::stock);
    }

    public record Open(int handSlot) implements CustomPacketPayload {
        public static final Type<Open> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "open_site_case"));
        @Override public Type<Open> type() { return TYPE; }
    }

    /// -1 takes parts from the held case. -2 supplies the selected empty
    /// slot from packed stock in the owner's inventory. A non-negative index
    /// packs from that quick slot. None of these messages contain item stacks.
    public record Pick(int handSlot, int index, int expected) implements CustomPacketPayload {
        public static final Type<Pick> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "pick_site_case"));
        @Override public Type<Pick> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToClient(Open.TYPE, ByteBufCodecs.VAR_INT.map(Open::new, Open::handSlot))
                .playToServer(Pick.TYPE, StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::handSlot,
                        ByteBufCodecs.VAR_INT, Pick::index, ByteBufCodecs.VAR_INT, Pick::expected, Pick::new),
                        (move, context) -> {
                            if (context.player() instanceof ServerPlayer worker) take(worker, move);
                        });
    }

    public SiteCaseItem(Properties properties) { super(properties); }

    public static int units(ItemStack box) {
        if (!box.is(ContentRegistry.SITE_CASE.get()) || box.getCount() != 1) return 0;
        if (box.getComponentsPatch().isEmpty()) return 1;
        var loaded = box.get(ContentRegistry.CASE_PARTS.get());
        return loaded != null && box.getComponentsPatch().size() == 1 ? loaded.size() : 0;
    }

    public static List<KitOrder> rows(ItemStack box) {
        var loaded = box.get(ContentRegistry.CASE_PARTS.get());
        return loaded != null && units(box) != 0 ? loaded.stock().rows() : List.of();
    }

    public static int filled(ItemStack box) {
        var loaded = box.get(ContentRegistry.CASE_PARTS.get());
        return loaded == null ? 0 : loaded.size();
    }

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        return Optional.ofNullable(stack.get(ContentRegistry.CASE_PARTS.get()));
    }

    @Override public boolean isBarVisible(ItemStack stack) { return filled(stack) > 0; }
    @Override public int getBarWidth(ItemStack stack) { return Math.ceilDiv(13 * filled(stack), LIMIT); }
    @Override public int getBarColor(ItemStack stack) { return filled(stack) == LIMIT ? 0xF0AE6F : 0x7DD9B7; }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || units(player.getMainHandItem()) <= 0)
            return InteractionResult.PASS;
        if (player instanceof ServerPlayer worker && ready(worker))
            PacketDistributor.sendToPlayer(worker, new Open(worker.getInventory().getSelectedSlot()));
        return InteractionResult.SUCCESS;
    }

    private static boolean ready(Player player) {
        return player.isAlive() && !player.isSpectator() && player.containerMenu == player.inventoryMenu
                && player.inventoryMenu.getCarried().isEmpty();
    }

    public static int token(ItemStack part) {
        return !part.isEmpty() && part.getComponentsPatch().isEmpty()
                ? new KitOrder(part.getItem(), part.getCount()).button() : -1;
    }

    static void adjust(ItemStack box, Item product, int change) {
        var counts = new LinkedHashMap<Item, Integer>();
        for (var row : rows(box)) counts.put(row.item(), row.target());
        if (counts.merge(product, change, Integer::sum) == 0) counts.remove(product);
        if (counts.isEmpty()) box.remove(ContentRegistry.CASE_PARTS.get());
        else box.set(ContentRegistry.CASE_PARTS.get(),
                new Contents(new KitDocketItem.Bill(KitOrder.forEquipment(counts))));
    }

    /// Cases have twelve compartments. An existing row can still be
    /// replenished after all twelve have been assigned.
    public static boolean hasRow(ItemStack box, Item product) {
        var stock = rows(box);
        if (stock.size() < KitOrder.LINES) return true;
        for (var row : stock) if (row.item() == product) return true;
        return false;
    }

    private static int store(ItemStack box, ItemStack source) {
        if (units(box) <= 0 || token(source) < 0 || !hasRow(box, source.getItem())) return 0;
        int amount = Math.min(LIMIT - filled(box), source.getCount());
        if (amount > 0) {
            adjust(box, source.getItem(), amount);
            source.shrink(amount);
        }
        return amount;
    }

    /// Right-click in the player's pack can load a spare component without
    /// opening a menu, or empty up to one legal stack. Never touch output
    /// slots, other people's stores, or a container with filtered slots.
    @Override public boolean overrideStackedOnOther(ItemStack box, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || player.isSpectator() || !player.isAlive()
                || player.containerMenu != player.inventoryMenu || slot.container != player.getInventory()
                || slot.getContainerSlot() < 0 || slot.getContainerSlot() >= Inventory.INVENTORY_SIZE
                || !slot.isActive() || !slot.mayPickup(player) || units(box) <= 0) return false;
        var source = slot.getItem();
        if (!source.isEmpty()) {
            if (token(source) < 0) return false;
            if (store(box, source) > 0) slot.setChanged();
            return true;
        }
        var parts = rows(box);
        if (parts.isEmpty()) return false;
        var row = parts.getFirst();
        var item = new ItemStack(row.item());
        int amount = Math.min(row.target(), Math.min(item.getMaxStackSize(), slot.getMaxStackSize(item)));
        if (amount <= 0) return false;
        item.setCount(amount);
        if (!slot.mayPlace(item)) return false;
        adjust(box, row.item(), -amount);
        slot.setByPlayer(item, ItemStack.EMPTY);
        return true;
    }

    /// Fill existing loose stock first. A second row of that kind is never
    /// created when topping up the existing quick slot suffices.
    public static int bay(Inventory inventory, Item product) {
        int empty = -1;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                if (empty < 0) empty = i;
            } else if (stack.is(product) && stack.getComponentsPatch().isEmpty() && stack.getCount() < stack.getMaxStackSize()) {
                return i;
            }
        }
        return empty;
    }

    public static int packed(Inventory inventory, Item product) {
        int count = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            var box = inventory.getItem(i);
            if (!box.is(ContentRegistry.SITE_CASE.get())) continue;
            for (var entry : rows(box)) if (entry.item() == product) count += entry.target();
        }
        return count;
    }

    /// A replenishment is an explicit inventory move. Never build a block,
    /// swap a held tool or infer the count from an untrusted client stack.
    private static void supply(ServerPlayer worker, int token) {
        var stock = KitOrder.parse(token);
        if (stock == null || stock.tool() != 0 || !worker.getMainHandItem().isEmpty() || worker.hasInfiniteMaterials()
                || !worker.mayBuild() || stock.target() > LIMIT
                || stock.target() > stock.item().getDefaultInstance().getMaxStackSize()) return;
        var inventory = worker.getInventory();
        int due = stock.target();
        if (packed(inventory, stock.item()) < due) return;
        for (int i = 0; i < Inventory.INVENTORY_SIZE && due > 0; i++) {
            var box = inventory.getItem(i);
            if (!box.is(ContentRegistry.SITE_CASE.get())) continue;
            for (var row : rows(box)) if (row.item() == stock.item()) {
                int amount = Math.min(due, row.target());
                adjust(box, row.item(), -amount);
                due -= amount;
                break;
            }
        }
        if (due == stock.target()) return;
        inventory.setItem(inventory.getSelectedSlot(), new ItemStack(stock.item(), stock.target() - due));
        inventory.setChanged();
        worker.inventoryMenu.broadcastChanges();
    }

    private static void take(ServerPlayer worker, Pick action) {
        Inventory inventory = worker.getInventory();
        var box = worker.getMainHandItem();
        if (!ready(worker) || action.handSlot != inventory.getSelectedSlot() || action.expected < 0) return;
        if (action.index == -2) {
            supply(worker, action.expected);
            return;
        }
        if (units(box) <= 0) return;
        if (action.index == -1) {
            var product = KitOrder.parse(action.expected);
            if (product == null || !rows(box).contains(product)) return;
            int slot = bay(inventory, product.item());
            if (slot < 0) return;
            var target = inventory.getItem(slot);
            int room = product.item().getDefaultInstance().getMaxStackSize() - target.getCount();
            int qty = Math.min(product.target(), room);
            if (qty <= 0) return;
            adjust(box, product.item(), -qty);
            if (target.isEmpty()) inventory.setItem(slot, new ItemStack(product.item(), qty));
            else target.grow(qty);
        } else {
            if (action.index < 0 || action.index >= Inventory.getSelectionSize()) return;
            var source = inventory.getItem(action.index);
            if (source == box || token(source) != action.expected || store(box, source) == 0) return;
        }
        inventory.setChanged();
        worker.inventoryMenu.broadcastChanges();
    }
}
