package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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

    /// Declaration order matters: the first industrial drawing for each
    /// product is what a sample at the gantry selects. Further variations
    /// are available on a signed drawing or a replenishment roll. Append
    /// only: AssemblyProgram uses these positions for extra menu actions.
    record Form(Identifier product, Identifier recipe, boolean automatic) {
        Form(String product, String recipe) { this(id(product), id(recipe), true); }

        // Salvaging a whole machine is an explicit choice. Never let the
        // unattended stock loop or a preassembly head take parked equipment.
        static Form refit(String product, String recipe) {
            return new Form(id(product), id(recipe), false);
        }

        // The primary drawing has a product code of its own. Use the
        // additional page for the standard recipe in that case.
        Identifier extra() { return preferred(product).equals(recipe) ? product : recipe; }
        String page() { return product.getPath() + "/" + extra().getPath(); }
    }

    static final List<Form> FORMS = List.of(
            new Form("belt", "belt_from_bearing"),
            new Form("fluid_pipe", "pipe_from_silica"),
            new Form("mechanical_press", "press_from_casing"),
            new Form("electric_motor", "motor_from_casing"),
            new Form("picker_arm", "picker_from_casing"),
            new Form("locator_table", "locator_from_casing"),
            new Form("jig_table", "jig_from_casing"),
            new Form("power_cable", "cable_from_strip"),
            new Form("shaft", "shaft_from_plates"),
            new Form("chute", "chute_from_steel"),
            new Form("return_casing", "return_casing_from_bearing"),
            new Form("moon_lens", "moon_lens_from_substrates"),
            new Form("electric_motor", "motor_from_windings"),
            new Form("electric_motor", "motor_from_coil"),
            new Form("power_cable", "cable_from_wire"),
            new Form("cell_dock", "cell_dock_from_coil"),
            new Form("picker_arm", "picker_from_gears"),
            new Form("shaft_clutch", "clutch_from_gears"),
            new Form("shaft_elbow", "elbow_from_gears"),
            new Form("moon_lens", "moon_lens_from_blanks"),
            new Form("canopy_optic", "canopy_optic_from_blanks"),
            new Form("prism_mirror", "prism_mirror_from_blanks"),
            new Form("river_pump", "pump_from_gears"),
            new Form("surge_tank", "tank_from_casing"),
            Form.refit("ore_crusher", "ore_crusher_from_press"),
            Form.refit("roll_stand", "roll_stand_from_press"));

    private static final Map<Identifier, Identifier> PRODUCTS;
    private static final Map<Identifier, List<Identifier>> ROUTES;
    static {
        var results = new HashMap<Identifier, Identifier>();
        var paths = new HashMap<Identifier, List<Identifier>>();
        for (var form : FORMS) {
            if (results.put(form.recipe(), form.product()) != null)
                throw new IllegalStateException("Repeated die " + form.recipe());
            // An empty list still admits a hand-laid or signed imprint,
            // without supplying a route to the automatic recipe search.
            var offers = paths.computeIfAbsent(form.product(), key -> new ArrayList<>());
            if (form.automatic()) offers.add(form.recipe());
        }
        PRODUCTS = Map.copyOf(results);
        paths.replaceAll((product, pathsForProduct) -> List.copyOf(pathsForProduct));
        ROUTES = Map.copyOf(paths);
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path); }
    private static Identifier productOf(Identifier key) { return PRODUCTS.getOrDefault(key, KitOrder.productOf(key)); }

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
        if (product == Items.AIR || !KitOrder.workshopItem(product)
                || imprint != null && imprint.length != PickSheet.AREA) return null;
        var recipes = level.recipeAccess();
        RecipeHolder<?> token;
        if (imprint != null && ROUTES.containsKey(target)) {
            // Reconstruct the signed recipe from the approved nine icons.
            // This also runs on chunk load and M rotation. Never accept a
            // recipe ID, quantity or private component from a client.
            var cells = new ArrayList<ItemStack>(PickSheet.AREA);
            for (var cell : imprint) cells.add(cell == Items.AIR ? ItemStack.EMPTY : new ItemStack(cell));
            var input = CraftingInput.of(3, 3, cells);
            token = recipes.getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
            if (token == null || !target.equals(productOf(token.id().identifier()))) return null;
        } else {
            token = recipes.byKey(ResourceKey.create(Registries.RECIPE, KitOrder.standard(target))).orElse(null);
            if (token == null) return null;
        }
        PickSheet plan = PickSheet.inspect(token, product, 1);
        if (plan == null || plan.result() > product.getDefaultInstance().getMaxStackSize()) return null;
        return new JigPattern(plan, token, imprint);
    }

    static Identifier preferred(Identifier target) {
        var drawing = ROUTES.get(target);
        return drawing == null || drawing.isEmpty() ? target : drawing.getFirst();
    }

    /// A sample at the overhead feeder selects the industrial bill. The die
    /// itself still stores just nine icons and survives removal of the feeder.
    static @Nullable SimpleContainer industrial(ServerLevel level, Item product, Identifier route) {
        if (!BuiltInRegistries.ITEM.getKey(product).equals(PRODUCTS.get(route))) return null;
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
    static List<JigPattern> alternatives(ServerLevel level, Item product) {
        var routes = ROUTES.get(BuiltInRegistries.ITEM.getKey(product));
        if (routes == null) return List.of();
        var result = new ArrayList<JigPattern>(routes.size());
        for (var key : routes) {
            var route = named(level, product, key);
            if (route != null) result.add(route);
        }
        return result;
    }

    static @Nullable JigPattern named(ServerLevel level, Item product, Identifier key) {
        var sample = industrial(level, product, key);
        if (sample == null) return null;
        var imprint = new Item[PickSheet.AREA];
        for (int i = 0; i < imprint.length; i++) imprint[i] = sample.getItem(i).getItem();
        var route = find(level, product, imprint);
        return route != null && route.key().equals(key) && !route.proof(level, sample).isEmpty() ? route : null;
    }

    PickSheet pick(int quantity) {
        int copies = Math.ceilDiv(Math.clamp(quantity, 1, 64), amount());
        return new PickSheet(product(), copies * amount(), copies, sheet.plan());
    }

    Identifier key() { return authority.id().identifier(); }

    PickSheet.Ticket quote(ServerLevel server, PickSheet.Survey survey) {
        return sheet.quote(server, this, survey);
    }

    PickSheet.Ticket collect(ServerLevel server, BlockPos pos, MachinePorts ports, @Nullable KitReach reach) {
        return sheet.read(server, pos, null, ports, this, reach);
    }

    /// The work estimate and the picker must agree on which blanks are
    /// interchangeable. An operator's explicit nine-cell imprint stays exact.
    List<Item> choices(int slot) {
        if (empty(slot)) return List.of();
        if (exact) return List.of(models[slot]);
        return sheet.plan()[slot].items().limit(KitQuote.ALTERNATIVES + 1L)
                .map(holder -> holder.value()).distinct()
                .sorted(java.util.Comparator.comparingInt(BuiltInRegistries.ITEM::getId)).toList();
    }

    /// Freeze just the ingredients booked for this cut. Do not imprint the
    /// main die; the next batch may use an entirely different species.
    JigPattern fixed() { return exact ? this : new JigPattern(sheet, authority, models); }

    @Nullable JigPattern fixed(ServerLevel level, Item[] chosen) {
        var cells = new ArrayList<ItemStack>(PickSheet.AREA);
        for (int slot = 0; slot < PickSheet.AREA; ++slot) {
            var blank = chosen[slot];
            var stack = blank == Items.AIR ? ItemStack.EMPTY : new ItemStack(blank);
            if (stack.isEmpty() ? !empty(slot) : !fits(slot, stack)) return null;
            cells.add(stack);
        }
        return proof(level, CraftingInput.of(3, 3, cells)).isEmpty()
                ? null : new JigPattern(sheet, authority, chosen);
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

    static boolean matches(ServerLevel level, Container tray, Identifier drawing) {
        var match = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, image(tray), level).orElse(null);
        return match != null && drawing.equals(match.id().identifier());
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
