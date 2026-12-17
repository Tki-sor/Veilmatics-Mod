package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.PickMatrix;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.jspecify.annotations.Nullable;

/// An ephemeral pull list for *one* real, server-loaded recipe. No warehouse
/// references, material counts or recipe snapshots survive a tick.
record PickSheet(Item output, int result, int copies, Ingredient[] plan) {
    private static final Direction[] NEIGHBORS = Direction.values();
    static final int AREA = 9;

    static @Nullable PickSheet find(ServerLevel server, KitOrder line, int requested) {
        if (line.tool() == 0) return find(server, line.item(), requested);
        var route = DieMark.resolve(server, line);
        return route == null ? null : route.pick(requested);
    }

    static @Nullable PickSheet find(ServerLevel server, Item output, int requested) {
        var id = KitOrder.standard(BuiltInRegistries.ITEM.getKey(output));
        if (!id.getNamespace().equals(Veilmatics.MOD_ID)) return null;
        var recipes = server.recipeAccess();
        var holder = recipes.byKey(ResourceKey.create(Registries.RECIPE, id)).orElse(null);
        return holder == null ? null : inspect(holder, output, requested);
    }

    /// Used by exact dies after the live grid has selected a whitelisted
    /// alternate. This never widens the ordinary, product-keyed pick list.
    static @Nullable PickSheet inspect(RecipeHolder<?> holder, Item output, int requested) {
        var item = BuiltInRegistries.ITEM.getKey(output);
        var key = holder.id().identifier();
        if (!key.getNamespace().equals(Veilmatics.MOD_ID)
                || !item.getNamespace().equals(Veilmatics.MOD_ID) && !key.equals(KitOrder.standard(item))) return null;
        var recipe = holder.value();
        var plan = new Ingredient[AREA];
        ItemStack product;
        // Only vanilla fixed-output crafting, never invoke third-party
        // assembly on empty inputs or infer a bill from tags alone.
        if (recipe instanceof ShapedRecipe shaped && shaped.getClass() == ShapedRecipe.class) {
            if (shaped.getWidth() > 3 || shaped.getHeight() > 3) return null;
            var cells = shaped.getIngredients();
            int w = shaped.getWidth();
            for (int i = 0; i < cells.size(); i++) plan[i % w + 3 * (i / w)] = cells.get(i).orElse(null);
            product = shaped.assemble(CraftingInput.EMPTY);
        } else if (recipe instanceof ShapelessRecipe mixed && mixed.getClass() == ShapelessRecipe.class) {
            var cells = mixed.placementInfo().ingredients();
            if (cells.size() > AREA) return null;
            for (int i = 0; i < cells.size(); i++) plan[i] = cells.get(i);
            product = mixed.result().create();
        } else return null;
        if (product.isEmpty() || !product.is(output) || !product.getComponentsPatch().isEmpty()) return null;
        int size = product.getCount();
        int copies = Math.ceilDiv(Math.clamp(requested, 1, 64), size);
        boolean present = false;
        for (var cell : plan) if (cell != null) {
            if (!cell.isSimple()) return null;
            present = true;
        }
        return present ? new PickSheet(output, size * copies, copies, plan) : null;
    }

    /// Handheld orders use their original, local six faces. Only a mounted
    /// and powered die can reserve stock from an explicit pickup.
    Ticket read(ServerLevel server, BlockPos origin, @Nullable Player operator) {
        return read(server, origin, operator, null, null, null);
    }

    static boolean stockroom(ServerLevel level, BlockPos pos) {
        var store = FreightBay.find(level, pos);
        return store != null && (store instanceof PalletRackEntity || WorksCrateBlock.accepts(level.getBlockState(pos)));
    }

    private static void sample(ServerLevel server, BlockPos pos, @Nullable Player operator, boolean mounted,
                               int copies, Map<Item, Stock> stores) {
        var bay = FreightBay.find(server, pos);
        if (bay == null || operator != null && !server.mayInteract(operator, pos)) return;
        if (mounted && !(bay instanceof PalletRackEntity) && !WorksCrateBlock.accepts(server.getBlockState(pos))) return;
        for (int index = 0; index < bay.getContainerSize(); index++) {
            ItemStack sample = bay.getItem(index);
            if (sample.isEmpty() || !sample.isComponentsPatchEmpty()
                    || sample.getMaxStackSize() < copies || sample.getCount() > sample.getMaxStackSize()) continue;
            stores.computeIfAbsent(sample.getItem(), Stock::new).add(pos, bay, index, sample);
        }
    }

    /// Unlike a kit, a sample is a real item already in storage. Use the
    /// same protected warehouse scan and single-owner handoff as crafting,
    /// without inventing a recipe for ores, plate stock, or chemical products.
    static Ticket assay(ServerLevel server, BlockPos origin, Player operator, List<Item> materials,
                        java.util.function.ToIntBiFunction<Item, Integer> request) {
        var stores = new LinkedHashMap<Item, Stock>();
        for (Direction face : NEIGHBORS) sample(server, origin.relative(face), operator, true, 1, stores);
        var stacks = new ItemStack[AREA];
        var icons = new Item[AREA];
        Arrays.fill(icons, Items.AIR);
        Arrays.fill(stacks, ItemStack.EMPTY);
        var kinds = List.copyOf(stores.values());
        int[] due = new int[kinds.size()];
        for (int i = 0; i < materials.size(); i++) {
            var item = materials.get(i);
            var stock = stores.get(item);
            int count = request.applyAsInt(item, stock == null ? 0 : stock.units);
            if (count == 0) continue;
            int index = stock == null ? -1 : kinds.indexOf(stock);
            if (index < 0 || due[index] != 0 || count < 0 || count > stock.units
                    || count > stock.sample.getMaxStackSize()) throw new IllegalArgumentException("Invalid assay request");
            icons[i] = item;
            stacks[i] = stock.sample.copyWithCount(count);
            due[index] = count;
        }
        return new Ticket(icons, 0, true, kinds, due, List.of(stacks));
    }

    Ticket read(ServerLevel server, BlockPos origin, @Nullable Player operator, @Nullable MachinePorts feeder,
                @Nullable JigPattern die, @Nullable KitReach reach) {
        return quote(server, die, inspect(server, origin, operator, feeder, reach, copies));
    }

    /// Only valid during one call to the selector. One read of the actual
    /// shelves supplies every candidate. Each quote has its own debits.
    record Survey(List<Stock> kinds) {
        boolean contains(ItemStack stack) {
            for (var row : kinds) if (row.sample.is(stack.getItem()))
                for (var source : row.slots) if (source.reference == stack) return true;
            return false;
        }

        /// A forecast is deliberately non-redeemable: none of its rows
        /// retain a single source slot, even when part of a lot is in stock.
        Survey expecting(Map<Item, Integer> moving) {
            if (moving.isEmpty()) return this;
            var totals = new LinkedHashMap<Item, Stock>();
            for (var row : kinds) {
                var copy = new Stock(row.sample.getItem());
                copy.units = row.units;
                totals.put(row.sample.getItem(), copy);
            }
            moving.forEach((item, units) -> totals.computeIfAbsent(item, Stock::new).units += units);
            return new Survey(List.copyOf(totals.values()));
        }
    }

    static Survey inspect(ServerLevel server, BlockPos origin, @Nullable Player operator,
                          @Nullable MachinePorts feeder, @Nullable KitReach reach, int copies) {
        Map<Item, Stock> stores = new LinkedHashMap<>();
        for (Direction direction : NEIGHBORS) {
            if (feeder != null && !LocatorTableEntity.input(feeder, direction)) continue;
            sample(server, origin.relative(direction), operator, feeder != null, copies, stores);
        }
        if (reach != null) for (var pos : reach.paths().keySet()) {
            if (origin.distManhattan(pos) <= 1 || !KitReach.live(server, pos)) continue;
            sample(server, pos, null, true, copies, stores);
        }
        return new Survey(List.copyOf(stores.values()));
    }

    Ticket quote(ServerLevel server, @Nullable JigPattern die, Survey survey) {
        var kinds = survey.kinds();
        int[] due = new int[kinds.size()];
        int[][] options = new int[AREA][];
        for (int i = 0; i < AREA; i++) {
            var needed = plan[i];
            if (needed != null) options[i] = IntStream.range(0, kinds.size())
                    .filter(j -> needed.test(kinds.get(j).sample)).toArray();
        }
        int[] assignment = PickMatrix.match(options, kinds.stream().mapToInt(s -> s.units / copies).toArray());
        int missing = 0;
        Item[] icons = new Item[AREA];
        Arrays.fill(icons, Items.AIR);
        var stacks = new ArrayList<ItemStack>(AREA);
        for (int slot = 0; slot < AREA; slot++) {
            ItemStack stack = ItemStack.EMPTY;
            if (plan[slot] != null) {
                if (assignment[slot] >= 0) {
                    var stock = kinds.get(assignment[slot]);
                    due[assignment[slot]] += copies;
                    icons[slot] = stock.sample.getItem();
                    stack = new ItemStack(icons[slot], copies);
                } else {
                    missing |= 1 << slot;
                    icons[slot] = plan[slot].items().findFirst().map(item -> item.value()).orElse(Items.AIR);
                }
            }
            stacks.add(stack);
        }
        // Datapacks may shadow a recipe with the same layout. Let the
        // actual crafting book choose before taking anything from a crate.
        boolean valid = true;
        if (missing == 0) {
            var input = CraftingInput.of(3, 3, stacks);
            if (die != null) valid = !die.proof(server, input).isEmpty();
            else {
                var match = server.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, server).orElse(null);
                valid = match != null && match.id().identifier().equals(KitOrder.standard(BuiltInRegistries.ITEM.getKey(output)));
            }
        }
        return new Ticket(icons, missing, valid, kinds, due, stacks);
    }

    private record Source(BlockPos pos, Container bay, int index, ItemStack reference, int count) {}

    private static final class Stock {
        final List<Source> slots = new ArrayList<>();
        final ItemStack sample;
        int units;

        Stock(Item material) { sample = material.getDefaultInstance(); }
        void add(BlockPos pos, Container bay, int index, ItemStack stack) {
            if (units >= AREA * 64) return;
            slots.add(new Source(pos, bay, index, stack, stack.getCount()));
            units += stack.getCount();
        }
    }

    record Ticket(Item[] icons, int missing, boolean valid, List<Stock> kinds, int[] due, List<ItemStack> stacks) {
        int spare(Item part) {
            for (int i = 0; i < due.length; i++) {
                var kind = kinds.get(i);
                if (kind.sample.is(part)) return kind.units - due[i];
            }
            return 0;
        }

        /// Resolve one path per accepted pocket. This uses the same order as
        /// the debit below. A shared bay may supply several identical pieces.
        @Nullable long[] routes(BlockPos origin, KitReach reach) {
            long[] lanes = null;
            for (int i = 0; i < due.length; ++i) if (due[i] > 0) {
                var kind = kinds.get(i);
                int left = due[i], slot = 0;
                for (var source : kind.slots) {
                    int n = Math.min(left, source.count);
                    long path = source.pos.distManhattan(origin) <= 1 ? 0 : reach.paths().get(source.pos);
                    if (path != 0 && lanes == null) lanes = new long[AREA];
                    for (int k = 0; k < n; k++) {
                        while (icons[slot] != kind.sample.getItem()) ++slot;
                        if (path != 0) lanes[slot] = path;
                        ++slot;
                    }
                    left -= n;
                    if (left == 0) break;
                }
            }
            return lanes;
        }

        /// Keep the entire matrix or leave it entirely in place. A change to
        /// any source between the power request and the handoff invalidates it.
        /// No setChanged / comparator callbacks run until the new owner holds it.
        @Nullable List<Container> take(ServerLevel server, ItemStack[] empty) {
            if (missing != 0 || !valid || Arrays.stream(empty).anyMatch(s -> !s.isEmpty())) return null;
            var stores = new ArrayList<Container>(6);
            var sources = new IdentityHashMap<ItemStack, Boolean>();
            for (int i = 0; i < due.length; ++i) if (due[i] > 0) {
                var kind = kinds.get(i);
                int left = due[i];
                for (var src : kind.slots) {
                    if (!stores.contains(src.bay)) {
                        if (FreightBay.find(server, src.pos) != src.bay) return null;
                        stores.add(src.bay);
                    }
                    ItemStack current = src.bay.getItem(src.index);
                    if (current != src.reference || current.getCount() != src.count
                            || sources.put(current, true) != null
                            || !ItemStack.isSameItemSameComponents(current, kind.sample)) return null;
                    left -= src.count;
                    if (left <= 0) break;
                }
                if (left > 0) return null;
            }
            for (int i = 0; i < AREA; i++) empty[i] = stacks.get(i);
            for (int i = 0; i < due.length; ++i) if (due[i] > 0) {
                var kind = kinds.get(i);
                int left = due[i];
                for (var src : kind.slots) {
                    int amount = Math.min(left, src.count);
                    src.reference.shrink(amount);
                    left -= amount;
                    if (left == 0) break;
                }
            }
            return stores;
        }
    }
}
