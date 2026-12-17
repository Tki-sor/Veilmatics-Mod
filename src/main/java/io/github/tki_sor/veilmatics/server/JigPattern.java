package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

/// A die is only a placement hint. Every cut is signed off by the live
/// crafting book, including reloads and recipes sharing a pattern.
final class JigPattern {
    private final PickSheet sheet;
    private final RecipeHolder<?> authority;

    // A part sample is still unambiguous: it means the default recipe.
    /// Alternate routes always carry a full, server-verified imprint.
    private static final Map<Identifier, Identifier> ALTERNATES = Map.ofEntries(
            Map.entry(id("belt_from_bearing"), id("belt")),
            Map.entry(id("pipe_from_silica"), id("fluid_pipe")),
            Map.entry(id("press_from_casing"), id("mechanical_press")),
            Map.entry(id("motor_from_casing"), id("electric_motor")),
            Map.entry(id("picker_from_casing"), id("picker_arm")),
            Map.entry(id("locator_from_casing"), id("locator_table")),
            Map.entry(id("jig_from_casing"), id("jig_table")),
            Map.entry(id("cable_from_strip"), id("power_cable")),
            Map.entry(id("shaft_from_plates"), id("shaft")),
            Map.entry(id("chute_from_steel"), id("chute")),
            Map.entry(id("return_casing_from_bearing"), id("return_casing")),
            Map.entry(id("moon_lens_from_substrates"), id("moon_lens")));

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path); }
    private static Identifier productOf(Identifier key) { return ALTERNATES.getOrDefault(key, key); }

    private final Item[] models = new Item[PickSheet.AREA];
    private final boolean exact;

    private JigPattern(PickSheet sheet, RecipeHolder<?> authority, Item @Nullable [] imprint) {
        this.authority = authority;
        exact = imprint != null;
        for (int i = 0; i < models.length; i++) {
            Ingredient cell = sheet.plan()[i];
            models[i] = exact ? imprint[i] : cell == null ? Items.AIR
                    : cell.items().findFirst().map(value -> value.value()).orElse(Items.AIR);
        }
        if (exact) {
            var plan = new Ingredient[models.length];
            for (int i = 0; i < models.length; i++) if (models[i] != Items.AIR) plan[i] = Ingredient.of(models[i]);
            this.sheet = new PickSheet(sheet.output(), sheet.result(), 1, plan);
        } else this.sheet = sheet;
    }

    static @Nullable JigPattern find(ServerLevel level, Item product, Item @Nullable [] imprint) {
        var target = BuiltInRegistries.ITEM.getKey(product);
        if (product == Items.AIR || !target.getNamespace().equals(Veilmatics.MOD_ID)
                || imprint != null && imprint.length != PickSheet.AREA) return null;
        var recipes = level.recipeAccess();
        RecipeHolder<?> token;
        if (imprint != null && ALTERNATES.containsValue(target)) {
            // Reconstruct the signed recipe from the approved nine icons.
            // This also runs on chunk load and M rotation. Never accept a
            // recipe ID, quantity or private component from a client.
            var cells = new ArrayList<ItemStack>(PickSheet.AREA);
            for (var cell : imprint) cells.add(cell == Items.AIR ? ItemStack.EMPTY : new ItemStack(cell));
            var input = CraftingInput.of(3, 3, cells);
            token = recipes.getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
            if (token == null || !target.equals(productOf(token.id().identifier()))) return null;
        } else {
            token = recipes.byKey(ResourceKey.create(Registries.RECIPE, target)).orElse(null);
            if (token == null) return null;
        }
        PickSheet plan = PickSheet.inspect(token, product, 1);
        if (plan == null || plan.result() > product.getDefaultInstance().getMaxStackSize()) return null;
        return new JigPattern(plan, token, imprint);
    }

    static Identifier preferred(Identifier target) {
        for (var entry : ALTERNATES.entrySet()) if (entry.getValue().equals(target)) return entry.getKey();
        return target;
    }

    /// A sample at the overhead feeder selects the industrial bill. The die
    /// itself still stores just nine icons and survives removal of the feeder.
    static @Nullable SimpleContainer industrial(ServerLevel level, Item product) {
        var target = BuiltInRegistries.ITEM.getKey(product);
        var route = preferred(target);
        if (route.equals(target)) return null;
        var token = level.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, route)).orElse(null);
        var plan = token == null ? null : PickSheet.inspect(token, product, 1);
        if (plan == null) return null;
        var grid = new SimpleContainer(PickSheet.AREA);
        for (int i = 0; i < PickSheet.AREA; i++) {
            var cell = plan.plan()[i];
            if (cell == null) continue;
            var sample = cell.items().findFirst().orElse(null);
            if (sample == null) return null;
            grid.setItem(i, new ItemStack(sample));
        }
        return grid;
    }

    /// Only a named, whitelisted industrial drawing can replace the
    /// regular cutting list. Never infer a route from a JEI example.
    static @Nullable JigPattern alternate(ServerLevel level, Item product) {
        var sample = industrial(level, product);
        if (sample == null) return null;
        var imprint = new Item[PickSheet.AREA];
        for (int i = 0; i < imprint.length; i++) imprint[i] = sample.getItem(i).getItem();
        var route = find(level, product, imprint);
        return route != null && !route.proof(level, sample).isEmpty() ? route : null;
    }

    PickSheet.Ticket quote(ServerLevel server, PickSheet.Survey survey) {
        return sheet.quote(server, this, survey);
    }

    PickSheet.Ticket collect(ServerLevel server, BlockPos pos, MachinePorts ports, @Nullable KitReach reach) {
        return sheet.read(server, pos, null, ports, this, reach);
    }

    /// Reserve exactly the same ingredients quoted by the automatic tooling.
    /// The main die remains free to choose among legal tag alternatives.
    JigPattern fixed() {
        return exact ? this : new JigPattern(sheet, authority, models);
    }

    boolean current(ServerLevel level) {
        return level.recipeAccess().byKey(authority.id()).orElse(null) == authority;
    }
    /// Never ask players for exactly oak planks when any wood will do.
    boolean interchangeable(int slot) {
        return !exact && !empty(slot) && sheet.plan()[slot].items().limit(2).count() > 1;
    }

    boolean imprinted() { return exact; }
    boolean sameAs(@Nullable JigPattern template) {
        return template != null && template.authority == authority && exact == template.exact
                && (!exact || java.util.Arrays.equals(models, template.models));
    }

    Item product() { return sheet.output(); }
    Item icon(int slot) { return models[slot]; }
    int amount() { return sheet.result(); }
    boolean empty(int slot) { return exact ? models[slot] == Items.AIR : sheet.plan()[slot] == null; }

    boolean fits(int slot, ItemStack item) {
        if (item.isEmpty() || empty(slot) || !item.getComponentsPatch().isEmpty()) return false;
        return exact ? item.is(models[slot]) : sheet.plan()[slot].test(item);
    }

    int notReady(Container tray) {
        int waiting = -1;
        for (int i = 0; i < models.length; i++) {
            ItemStack stack = tray.getItem(i);
            if (!stack.isEmpty() && !fits(i, stack)) return i;
            if (waiting < 0 && stack.isEmpty() && !empty(i)) waiting = i;
        }
        return waiting;
    }

    private static CraftingInput image(Container tray) {
        var parts = new ArrayList<ItemStack>(PickSheet.AREA);
        for (int i = 0; i < PickSheet.AREA; i++) {
            ItemStack stack = tray.getItem(i);
            parts.add(stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
        }
        return CraftingInput.of(3, 3, parts);
    }

    /// Hand-laid off-centre or mirrored dies retain the player's orientation.
    static Item survey(ServerLevel level, Container tray) {
        var input = image(tray);
        var match = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
        if (match == null) return Items.AIR;
        return BuiltInRegistries.ITEM.getOptional(productOf(match.id().identifier())).orElse(Items.AIR);
    }

    /// No automation of special recipes, inventories, or component-bearing
    /// outputs. Never void a bucket, a tool, or any other crafting remainder.
    ItemStack proof(ServerLevel level, Container tray) {
        if (notReady(tray) >= 0) return ItemStack.EMPTY;
        return proof(level, image(tray));
    }

    ItemStack proof(ServerLevel level, CraftingInput input) {
        var match = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
        if (match == null || !match.id().equals(authority.id()) || !current(level)) return ItemStack.EMPTY;
        var recipe = match.value();
        for (var returned : recipe.getRemainingItems(input)) if (!returned.isEmpty()) return ItemStack.EMPTY;
        var batch = recipe.assemble(input);
        return !batch.isEmpty() && batch.is(sheet.output()) && batch.getCount() == sheet.result()
                && batch.getComponentsPatch().isEmpty() && batch.isItemEnabled(level.enabledFeatures())
                ? batch : ItemStack.EMPTY;
    }
}
