package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

/// A die is only a placement hint. Every cut is signed off by the live
/// crafting book, including reloads and recipes sharing a pattern.
final class JigPattern {
    private final PickSheet sheet;
    private final Object authority;
    private final Item[] models = new Item[PickSheet.AREA];
    private final boolean exact;

    private JigPattern(PickSheet sheet, Object authority, Item @Nullable [] imprint) {
        this.sheet = sheet;
        this.authority = authority;
        exact = imprint != null;
        for (int i = 0; i < models.length; i++) {
            Ingredient cell = sheet.plan()[i];
            models[i] = exact ? imprint[i] : cell == null ? Items.AIR
                    : cell.items().findFirst().map(value -> value.value()).orElse(Items.AIR);
        }
    }

    static @Nullable JigPattern find(ServerLevel level, Item product, Item @Nullable [] imprint) {
        PickSheet plan = PickSheet.find(level, product, 1);
        if (plan == null || plan.result() > product.getDefaultInstance().getMaxStackSize()) return null;
        var token = authority(level, product);
        return token == null ? null : new JigPattern(plan, token, imprint);
    }

    private static @Nullable Object authority(ServerLevel level, Item product) {
        return level.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE,
                BuiltInRegistries.ITEM.getKey(product))).orElse(null);
    }

    boolean current(ServerLevel level) { return authority(level, sheet.output()) == authority; }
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
        return BuiltInRegistries.ITEM.getOptional(match.id().identifier()).orElse(Items.AIR);
    }

    /// No automation of special recipes, inventories, or component-bearing
    /// outputs. Never void a bucket, a tool, or any other crafting remainder.
    ItemStack proof(ServerLevel level, Container tray) {
        if (notReady(tray) >= 0) return ItemStack.EMPTY;
        var input = image(tray);
        var match = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
        if (match == null || !match.id().identifier().equals(BuiltInRegistries.ITEM.getKey(sheet.output()))
                || !current(level)) return ItemStack.EMPTY;
        var recipe = match.value();
        for (var returned : recipe.getRemainingItems(input)) if (!returned.isEmpty()) return ItemStack.EMPTY;
        var batch = recipe.assemble(input);
        return !batch.isEmpty() && batch.is(sheet.output()) && batch.getCount() == sheet.result()
                && batch.getComponentsPatch().isEmpty() && batch.isItemEnabled(level.enabledFeatures())
                ? batch : ItemStack.EMPTY;
    }
}
