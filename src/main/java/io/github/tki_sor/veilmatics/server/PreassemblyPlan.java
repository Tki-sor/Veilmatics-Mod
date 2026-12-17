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

    PreassemblyPlan(ServerLevel level, PickSheet.Ticket parent) {
        this.level = level;
        this.parent = parent;
    }

    /// Cap the tool rack at these seven drawings. The strict order is also
    /// a cycle barrier if a datapack reverses a recipe. Shaft blanks are
    /// shared by bearings and trays, so expand their demands first.
    private static int rank(Item part) {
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

    @Nullable JigPattern next(JigPattern finish) {
        var demand = new LinkedHashMap<Item, Integer>();
        var full = new ArrayList<>(parent.stacks());
        for (int i = 0; i < PickSheet.AREA; i++) if ((parent.missing() & 1 << i) != 0) {
            var item = parent.icons()[i];
            if (rank(item) == 0 || item == finish.product()) {
                shortage = item;
                return null;
            }
            demand.merge(item, 1, Integer::sum);
            full.set(i, new ItemStack(item));
        }
        if (finish.proof(level, CraftingInput.of(3, 3, full)).isEmpty()) return null;
        return expand(demand, null);
    }

    private @Nullable JigPattern expand(Map<Item, Integer> demand, @Nullable JigPattern first) {
        Item part = Items.AIR;
        for (var line : demand.entrySet()) if (line.getValue() > 0) {
            int tier = rank(line.getKey());
            if (tier == 0) {
                if (shortage == Items.AIR) shortage = line.getKey();
                return null;
            }
            if (tier > rank(part)) part = line.getKey();
        }
        if (part == Items.AIR) return first;
        for (var die : tools.computeIfAbsent(part, this::drawings)) {
            int batches = Math.ceilDiv(demand.get(part), die.amount());
            var branch = new LinkedHashMap<>(demand);
            branch.remove(part);
            for (int i = 0; i < PickSheet.AREA; ++i) {
                Item blank = die.icon(i);
                if (blank == Items.AIR) continue;
                int prior = branch.computeIfAbsent(blank, item -> -parent.spare(item));
                branch.put(blank, prior + batches);
            }
            var result = expand(branch, die);
            if (result != null) return result;
        }
        if (shortage == Items.AIR) shortage = part;
        return null;
    }

    private List<JigPattern> drawings(Item output) {
        if (Manufacturing.missing(level, output) != null) return List.of();
        var options = new ArrayList<JigPattern>(2);
        var grid = JigPattern.industrial(level, output);
        if (grid != null) {
            var imprint = new Item[PickSheet.AREA];
            for (int i = 0; i < imprint.length; i++) imprint[i] = grid.getItem(i).getItem();
            add(options, JigPattern.find(level, output, imprint));
        }
        add(options, JigPattern.find(level, output, null));
        return options;
    }

    private void add(List<JigPattern> options, @Nullable JigPattern die) {
        if (die == null) return;
        var cells = new ArrayList<ItemStack>(PickSheet.AREA);
        for (int i = 0; i < PickSheet.AREA; ++i) {
            Item item = die.icon(i);
            if (rank(item) >= rank(die.product()) || item == Items.AIR && !die.empty(i)) return;
            cells.add(item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item));
        }
        if (!die.proof(level, CraftingInput.of(3, 3, cells)).isEmpty()) options.add(die.fixed());
    }
}
