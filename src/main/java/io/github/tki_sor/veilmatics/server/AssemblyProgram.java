package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeMap;
import org.jspecify.annotations.Nullable;

/// A drawing is not a stack transfer. The only thing that can cross the wire
/// is a row in a known catalogue. The real die, supplies and power stay local.
public final class AssemblyProgram {
    private AssemblyProgram() {}

    public enum State {
        MISSING, OUT_OF_REACH, BUSY, READY;
        private static final State[] VALUES = values();
        static State decode(int code) { return code >= 0 && code < VALUES.length ? VALUES[code] : MISSING; }
    }

    // Raw components and new machines not on a site docket yet. Keep the
    // existing portable machine numbers stable, even if one graduates.
    private static final int MACHINES = 32;
    private static final List<Supplier<? extends Item>> PARTS = List.of(
            PRECISION_BEARING, CONTROL_CIRCUIT, MACHINE_CASING,
            CRYSTAL_RETORT_ITEM, ORE_CRUSHER_ITEM, EXHAUST_TURBINE_ITEM,
            BLAST_FOUNDRY_ITEM, MOON_LENS_ITEM, MOON_DRIVE, MOON_CELL,
            LOAD_SPECIMEN, INDUCTION_SPECIMEN);

    static int index(Item item) {
        int machine = new KitOrder(item, 1).catalogIndex();
        // Printed parts also have older drawing numbers. A machine keeps
        // its catalogue number; a loose component keeps its drawing number.
        if (machine < 0 || !(item instanceof BlockItem)) {
            for (int i = 0; i < PARTS.size(); i++) if (PARTS.get(i).get() == item) return i;
        }
        return machine < 0 ? -1 : MACHINES + machine;
    }

    private static @Nullable Item product(int code) {
        if (code >= MACHINES && code < MACHINES + KitOrder.capacity()) return KitOrder.catalog(code - MACHINES);
        return code >= 0 && code < PARTS.size() ? PARTS.get(code).get() : null;
    }

    public record Bill(Item product, int units, List<List<Item>> slots) {}

    /// Decode the same shaped/shapeless recipes as the live die. Don't teach
    /// the catalogue a second set of quantities or display a missing recipe.
    public static List<Bill> drawings(RecipeMap recipes) {
        var list = new ArrayList<Bill>();
        for (int code = 0; code < MACHINES + KitOrder.capacity(); code++) {
            Item item = product(code);
            if (item == null || index(item) != code) continue;
            var bill = read(recipes, item);
            if (bill != null) list.add(bill);
        }
        return List.copyOf(list);
    }

    private static @Nullable Bill read(RecipeMap recipes, Item item) {
        var id = BuiltInRegistries.ITEM.getKey(item);
        var token = recipes.byKey(ResourceKey.create(Registries.RECIPE, JigPattern.preferred(id)));
        boolean imprint = token != null && !token.id().identifier().equals(id);
        if (token == null) token = recipes.byKey(ResourceKey.create(Registries.RECIPE, id));
        if (token == null || !(token.value() instanceof CraftingRecipe cut)) return null;
        var sheet = PickSheet.inspect(token, item, 1);
        if (sheet == null || sheet.result() > item.getDefaultInstance().getMaxStackSize()) return null;
        var slots = new ArrayList<List<Item>>(PickSheet.AREA);
        var check = new ArrayList<ItemStack>(PickSheet.AREA);
        for (var cell : sheet.plan()) {
            if (cell == null) {
                slots.add(List.of());
                check.add(ItemStack.EMPTY);
            } else {
                var options = cell.items().map(holder -> holder.value());
                var choices = (imprint ? options.limit(1) : options).toList();
                if (choices.isEmpty()) return null;
                slots.add(choices);
                check.add(new ItemStack(choices.getFirst()));
            }
        }
        for (var rest : cut.getRemainingItems(CraftingInput.of(3, 3, check))) if (!rest.isEmpty()) return null;
        return new Bill(item, sheet.result(), List.copyOf(slots));
    }

    record Station(State state, @Nullable LocatorTableEntity bed, @Nullable JigTableEntity jig) {
        boolean apply(ServerPlayer player, int code) {
            Item item = product(code);
            if (state != State.READY || bed == null || jig == null || item == null || index(item) != code) return false;
            // loadProgram resolves and verifies the current recipe on the
            // server again; it never moves an item into either inventory.
            player.sendOverlayMessage(bed.loadProgram(player.level(), player, new ItemStack(item)));
            return jig.product() == item;
        }
    }

    static Station inspect(ServerPlayer player, BlockPos pos) {
        var level = player.level();
        var station = level.getBlockEntity(pos);
        var bed = station instanceof LocatorTableEntity loc ? loc
                : station instanceof JigTableEntity jig ? LocatorTableEntity.aheadOf(level, jig) : null;
        var jig = bed == null ? null : bed.mate(level);
        if (bed == null || jig == null || !bed.active(level) || station != bed && station != jig)
            return new Station(State.MISSING, null, null);
        BlockPos headPos = bed.getBlockPos().above();
        var head = PowerCableBlock.loaded(level, headPos);
        if (head == null || !(head.getBlock() instanceof AssemblyGantryBlock)
                || !AssemblyGantryBlock.fits(head, bed.getBlockState()))
            return new Station(State.MISSING, null, null);
        if (!MachinePorts.permitted(player, level, headPos) || !MachinePorts.permitted(player, level, jig.getBlockPos())
                || !MachinePorts.permitted(player, level, bed.getBlockPos())) return new Station(State.OUT_OF_REACH, bed, jig);
        long tick = level.getGameTime();
        if (!jig.blank() || !jig.stowed(tick) || !jig.isEmpty() || !bed.stowed(tick) || !bed.isEmpty())
            return new Station(State.BUSY, bed, jig);
        return new Station(State.READY, bed, jig);
    }
}
