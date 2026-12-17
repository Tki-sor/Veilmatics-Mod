package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import org.jspecify.annotations.Nullable;

/// Find the next real cut for ONE incomplete fixture. Never expand the
/// whole order. Reserve materials for the parent first, pool repeated
/// blanks by type and only quote a route if the downstream kit can close.
/// The plan is discarded before any power transfer or inventory mutation.
final class PreassemblyPlan {
    private final ServerLevel level;
    private final PickSheet.Ticket parent;
    private final Map<Item, List<JigPattern>> tools = new HashMap<>();
    private Item shortage = Items.AIR;
    private int missing;

    PreassemblyPlan(ServerLevel level, PickSheet.Ticket parent) {
        this.level = level;
        this.parent = parent;
    }

    /// Only these components can be cut overhead. The strict order is also
    /// a cycle barrier if a datapack reverses a recipe. The overhead tools
    /// may prepare a new pick station, but only the finishing table can make
    /// another complete gantry or another preassembly head. Expand a grip
    /// before its arm; this pools the bearings and shafts across both jobs.
    static int rank(Item part) {
        if (part == DEMAND_FEEDER_ITEM.get()) return 16;
        if (part == BELT_ITEM.get()) return 15;
        if (part == Items.RAIL) return 14;
        if (part == Items.HOPPER || part == Items.BARREL) return 13;
        if (part == STOCK_GRIP_ITEM.get()) return 12;
        if (part == PICKER_ARM_ITEM.get()) return 11;
        if (part == KITTING_RAIL_ITEM.get()) return 10;
        if (part == SHAFT_CLUTCH_ITEM.get()) return 9;
        if (part == ELECTRIC_MOTOR_ITEM.get()) return 8;
        if (part == PRECISION_BEARING.get()) return 7;
        if (part == TRANSFER_TRAY_ITEM.get()) return 6;
        if (part == MACHINE_CASING.get()) return 5;
        if (part == CONTROL_CIRCUIT.get()) return 4;
        if (part == FLUID_PIPE_ITEM.get()) return 3;
        if (part == POWER_CABLE_ITEM.get()) return 2;
        if (part == SHAFT_ITEM.get()) return 1;
        return 0;
    }

    Item shortage() { return shortage; }
    int missing() { return missing; }

    @Nullable JigPattern next(JigPattern finish) {
        return choose(finish, null);
    }

    /// Split only the winning recipe tree. Parent slots are already spoken
    /// for. A lower head can make its shafts now; a bearing that needs those
    /// same shafts cannot start until they actually reach a store.
    List<JigPattern> ready(JigPattern finish, int width) {
        if (width <= 1) {
            var one = next(finish);
            return one == null ? List.of() : List.of(one);
        }
        var wave = new Wave(width);
        choose(finish, wave);
        return wave.cuts;
    }

    private final class Wave {
        private final int width;
        private final List<JigPattern> cuts = new ArrayList<>();
        private final Map<Item, Integer> left = new HashMap<>();

        Wave(int width) { this.width = width; }

        void include(JigPattern die, int batches) {
            if (cuts.size() >= width) return;
            var inputs = new HashMap<Item, Integer>();
            for (int i = 0; i < PickSheet.AREA; ++i)
                if (die.icon(i) != Items.AIR) inputs.merge(die.icon(i), 1, Integer::sum);
            int copies = Math.min(width - cuts.size(), batches);
            for (var row : inputs.entrySet())
                copies = Math.min(copies, left.computeIfAbsent(row.getKey(), parent::spare) / row.getValue());
            if (copies <= 0) return;
            for (var row : inputs.entrySet())
                left.put(row.getKey(), left.get(row.getKey()) - row.getValue() * copies);
            for (int n = 0; n < copies; ++n) cuts.add(die);
        }
    }

    private @Nullable JigPattern choose(JigPattern finish, @Nullable Wave wave) {
        var demand = new LinkedHashMap<Item, Integer>();
        var full = new ArrayList<>(parent.stacks());
        for (int i = 0; i < PickSheet.AREA; i++) if ((parent.missing() & 1 << i) != 0) {
            var item = parent.icons()[i];
            if (rank(item) == 0 || item == finish.product()) {
                shortage = item;
                for (int n = 0; n < PickSheet.AREA; ++n) {
                    if ((parent.missing() & 1 << n) != 0 && parent.icons()[n] == item) missing++;
                }
                return null;
            }
            demand.merge(item, 1, Integer::sum);
            full.set(i, new ItemStack(item));
        }
        if (finish.proof(level, CraftingInput.of(3, 3, full)).isEmpty()) return null;
        return expand(demand, null, wave);
    }

    private @Nullable JigPattern expand(Map<Item, Integer> demand, @Nullable JigPattern first, @Nullable Wave wave) {
        Item part = Items.AIR;
        for (var line : demand.entrySet()) if (line.getValue() > 0) {
            int tier = rank(line.getKey());
            if (tier == 0) {
                if (shortage == Items.AIR) {
                    shortage = line.getKey();
                    missing = line.getValue();
                }
                return null;
            }
            if (tier > rank(part)) part = line.getKey();
        }
        if (part == Items.AIR) return first;
        for (var die : tools(part)) {
            int batches = Math.ceilDiv(demand.get(part), die.amount());
            var branch = new LinkedHashMap<>(demand);
            branch.remove(part);
            var cut = reserve(die, batches, branch, Map.of());
            if (cut == null) continue;
            var result = expand(branch, cut, wave);
            if (result != null) {
                if (wave != null) wave.include(cut, batches);
                return result;
            }
        }
        if (shortage == Items.AIR) {
            shortage = part;
            missing = demand.get(part);
        }
        return null;
    }

    /// Reserve fixed squares first, then fill tagged squares from unclaimed
    /// local stacks before asking a supplier for anything. Debit each choice
    /// in bulk: a large work order never creates a search tree of wood species.
    /// Only this wave's first cut needs an exact nine-cell imprint. Subsequent
    /// waves read the real shelves again after delivery.
    @Nullable JigPattern reserve(JigPattern die, int batches, Map<Item, Integer> branch,
                                 Map<Item, Integer> offer) {
        var chosen = die.imprinted() ? null : new Item[PickSheet.AREA];
        for (int slot = 0; slot < PickSheet.AREA; ++slot) {
            var blank = die.icon(slot);
            if (chosen != null) chosen[slot] = blank;
            if (blank == Items.AIR || die.interchangeable(slot)) continue;
            book(branch, blank, batches);
        }
        if (chosen == null) return die;
        for (int slot = 0; slot < PickSheet.AREA; ++slot) {
            if (!die.interchangeable(slot)) continue;
            var choices = die.choices(slot);
            int left = batches;
            for (int source = 0; source < 2 && left > 0; ++source) {
                for (var item : choices) {
                    int due = branch.computeIfAbsent(item, key -> -parent.spare(key));
                    int supply = source == 0 ? 0 : offer.getOrDefault(item, 0);
                    int take = Math.min(left, supply - due);
                    if (take <= 0) continue;
                    if (left == batches) chosen[slot] = item;
                    branch.put(item, due + take);
                    left -= take;
                    if (left == 0) break;
                }
            }
            if (left > 0) book(branch, die.icon(slot), left);
        }
        return die.fixed(level, chosen);
    }

    private void book(Map<Item, Integer> branch, Item blank, int count) {
        int prior = branch.computeIfAbsent(blank, item -> -parent.spare(item));
        branch.put(blank, prior + count);
    }

    List<JigPattern> tools(Item part) { return tools.computeIfAbsent(part, item -> drawings(level, item)); }

    static List<JigPattern> drawings(ServerLevel level, Item output) {
        if (Manufacturing.missing(level, output) != null) return List.of();
        var options = new ArrayList<JigPattern>(2);
        for (var alternate : JigPattern.alternatives(level, output)) add(level, options, alternate);
        add(level, options, JigPattern.find(level, output, null));
        return options;
    }

    private static void add(ServerLevel level, List<JigPattern> options, @Nullable JigPattern die) {
        if (die == null) return;
        var cells = new ArrayList<ItemStack>(PickSheet.AREA);
        boolean mixed = false;
        int tier = rank(die.product());
        for (int i = 0; i < PickSheet.AREA; ++i) {
            Item item = die.icon(i);
            if (rank(item) >= tier || item == Items.AIR && !die.empty(i)) return;
            if (die.interchangeable(i)) {
                var choices = die.choices(i);
                if (choices.isEmpty() || choices.size() > KitQuote.ALTERNATIVES) return;
                for (var blank : choices) if (blank == Items.AIR || rank(blank) >= tier) return;
                mixed = true;
            }
            cells.add(item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item));
        }
        if (!die.proof(level, CraftingInput.of(3, 3, cells)).isEmpty()) options.add(mixed ? die : die.fixed());
    }
}
