package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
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
    // 0..31: parts. 32..287: the append-only KitOrder catalogue. The
    // extension is independent of recipe order and remains below 512.
    private static final int EXTENSION = 320;
    private static final List<Supplier<? extends Item>> PARTS = List.of(
            PRECISION_BEARING, CONTROL_CIRCUIT, MACHINE_CASING,
            CRYSTAL_RETORT_ITEM, ORE_CRUSHER_ITEM, EXHAUST_TURBINE_ITEM,
            BLAST_FOUNDRY_ITEM, MOON_LENS_ITEM, MOON_DRIVE, MOON_CELL,
            LOAD_SPECIMEN, INDUCTION_SPECIMEN);

    /// Recipe displays show tool compatibility. Actual work still
    /// requires the live recipe, technology and materials.
    public static boolean precut(Item item) {
        return PreassemblyPlan.rank(item) > 0;
    }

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

    /// Preserve the original machine pages and requests. Extra pages
    /// address a particular, predeclared route, never an arbitrary recipe.
    static int index(Item item, String page) {
        int base = index(item);
        if (base < 0) return -1;
        var id = BuiltInRegistries.ITEM.getKey(item);
        if (id.getPath().equals(page)) return base;
        for (int i = 0; i < JigPattern.FORMS.size(); i++) {
            var form = JigPattern.FORMS.get(i);
            if (form.product().equals(id) && form.page().equals(page)) return EXTENSION + i;
        }
        return -1;
    }

    /// A recipe page can also be pasted into the paper ticket at a picking
    /// bench. Resolve the exact same two handles as the real die, including
    /// a deliberate choice of the ordinary recipe over the preferred one.
    public static @Nullable KitOrder order(Item item, String page, int units) {
        int code = index(item, page);
        if (code < 0 || units <= 0 || units > KitOrder.AMOUNT) return null;
        var row = new KitOrder(item, units);
        if (row.catalogIndex() < 0) return null;
        if (!row.hasDrawings()) return row;
        var product = BuiltInRegistries.ITEM.getKey(item);
        var key = code < EXTENSION ? JigPattern.preferred(product)
                : JigPattern.FORMS.get(code - EXTENSION).extra();
        if (key.equals(product)) key = KitOrder.standard(product);
        for (var mark : DieMark.forItem(item))
            if (mark.recipe().equals(key)) return new KitOrder(item, units, mark.code());
        return null;
    }

    public record Bill(Item product, int units, List<List<Item>> slots, String page) {}

    /// Decode the same shaped/shapeless recipes as the live die. Don't teach
    /// the catalogue a second set of quantities or display a missing recipe.
    public static List<Bill> drawings(RecipeMap recipes) {
        var list = new ArrayList<Bill>();
        for (int code = 0; code < MACHINES + KitOrder.capacity(); code++) {
            Item item = product(code);
            if (item == null || index(item) != code) continue;
            var id = BuiltInRegistries.ITEM.getKey(item);
            var main = read(recipes, item, JigPattern.preferred(id), id.getPath());
            if (main != null) list.add(main);
            for (var form : JigPattern.FORMS) {
                if (!form.product().equals(id)) continue;
                var bill = read(recipes, item, form.extra(), form.page());
                if (bill != null) list.add(bill);
            }
        }
        return List.copyOf(list);
    }

    private static @Nullable Bill read(RecipeMap recipes, Item item, Identifier drawing, String page) {
        boolean imprint = !drawing.equals(BuiltInRegistries.ITEM.getKey(item));
        var key = imprint ? drawing : KitOrder.standard(drawing);
        var token = recipes.byKey(ResourceKey.create(Registries.RECIPE, key));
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
        return new Bill(item, sheet.result(), List.copyOf(slots), page);
    }

    record Station(State state, @Nullable LocatorTableEntity bed, @Nullable JigTableEntity jig) {
        boolean apply(ServerPlayer player, int code) {
            if (state != State.READY || bed == null || jig == null) return false;
            Item item;
            Identifier key;
            if (code >= EXTENSION) {
                if (code - EXTENSION >= JigPattern.FORMS.size()) return false;
                var form = JigPattern.FORMS.get(code - EXTENSION);
                item = BuiltInRegistries.ITEM.getOptional(form.product()).orElse(null);
                if (item == null || index(item, form.page()) != code) return false;
                key = form.extra();
            } else {
                item = product(code);
                if (item == null || index(item) != code) return false;
                key = JigPattern.preferred(BuiltInRegistries.ITEM.getKey(item));
            }
            // The projection transmits a bounded drawing number, not item
            // data. Re-resolve the live recipe before touching either bed.
            player.sendOverlayMessage(bed.loadProgram(player.level(), player, new ItemStack(item), key));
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
