package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/// A work ticket is a requested number of finished machines, not a grant
/// of materials. The server supplies the item, reads the player's current
/// inventory and resolves the active recipe independently at every press.
public record KitOrder(Item item, int target) {
    private static final int TOKEN = 0x4B000000;
    private static final int AMOUNT = (1 << 20) - 1;
    // Device positions are also the persistent code on printed site dockets.
    // Append only, never reuse a code. A ticket has four bits for this field.
    static final int LINES = 12;
    private static final List<Supplier<? extends Item>> PRODUCTS = List.of(
            ELECTROLYSIS_CELL_ITEM, RIVER_PUMP_ITEM, STEAM_GENERATOR_ITEM, SURGE_TANK_ITEM,
            ARCANE_ASSEMBLER_ITEM, MOON_RESONATOR_ITEM, FLUID_PIPE_ITEM, POWER_CABLE_ITEM,
            SHAFT_ITEM, WATER_WHEEL_ITEM, BELT_ITEM, SERVICE_DECK_ITEM);

    public static Item catalog(int id) { return PRODUCTS.get(id).get(); }
    public static int capacity() { return PRODUCTS.size(); }

    public static List<KitOrder> forEquipment(java.util.Map<Item, Integer> list) {
        var entries = new java.util.ArrayList<KitOrder>();
        for (var product : PRODUCTS) {
            Item item = product.get();
            Integer target = list.get(item);
            if (target != null && target > 0 && target <= AMOUNT) entries.add(new KitOrder(item, target));
        }
        return list.size() == entries.size() ? List.copyOf(entries) : List.of();
    }

    /// Actual parts already travelling with the builder count. The dock slip
    /// itself specifies targets, never materials, and does not count as stock.
    public static int carrying(Inventory inventory, Item product) {
        return inventory.countItem(product) + SiteCaseItem.packed(inventory, product);
    }

    public int count(Inventory inventory) {
        return carrying(inventory, item);
    }

    public int needed(Inventory inventory) {
        return Math.clamp(target - count(inventory), 0, 64);
    }

    public int button() {
        for (int i = 0; i < PRODUCTS.size(); i++)
            if (item == PRODUCTS.get(i).get() && target > 0 && target <= AMOUNT) return TOKEN | (i << 20) | target;
        return -1;
    }

    static @Nullable KitOrder parse(int packet) {
        if ((packet & 0xFF000000) != TOKEN) return null;
        int id = (packet >>> 20) & 15, goal = packet & AMOUNT;
        if (id >= PRODUCTS.size() || goal == 0) return null;
        return new KitOrder(PRODUCTS.get(id).get(), goal);
    }
}
