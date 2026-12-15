package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import io.github.tki_sor.veilmatics.client.Fieldbook;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/// JEI discovers this class on its client. Veilmatics never references it from its own entry points.
@JeiPlugin
public final class VeilmaticsJeiPlugin implements IModPlugin {
    private static final Identifier UID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "machines");

    @Override
    public Identifier getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGlobalGuiHandler(new FieldbookLookup());
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        Fieldbook.ingredientKeys(() -> FieldbookLookup.keys(runtime.getKeyMappings()));
    }

    @Override
    public void onRuntimeUnavailable() {
        Fieldbook.ingredientKeys(null);
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var gui = registration.getJeiHelpers().getGuiHelper();
        for (var machine : MachineRecipe.Machine.values())
            registration.addRecipeCategories(new MachineRecipeCategory(machine, gui));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        for (var machine : MachineRecipe.Machine.values())
            registration.addRecipes(machine.type, MachineRecipes.forMachine(machine));
        // A site or a natural growth condition is not an inventory ingredient.
        source(registration, "source.stone", ContentRegistry.ROCK_CONDENSER_ITEM.get(), Items.COBBLESTONE);
        source(registration, "source.amethyst", ContentRegistry.AMETHYST_COLLECTOR_ITEM.get(), Items.AMETHYST_SHARD);
    }

    private static void source(IRecipeRegistration registration, String key, ItemLike machine, ItemLike output) {
        var workstation = new ItemStack(machine);
        registration.addItemStackInfo(List.of(workstation, new ItemStack(output)), text(key, workstation.getHoverName()));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (var machine : MachineRecipe.Machine.values())
            registration.addCraftingStation(machine.type, machine.blockItem());
    }
}
