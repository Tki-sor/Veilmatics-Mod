package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import java.util.function.Consumer;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/// Follow a real JEI record, preserving the game screen and JEI's own lookup history.
/// No synthetic outputs, network messages or hidden recipes are needed for an illustration.
public final class MachineBook {
    private static @Nullable IJeiRuntime runtime;

    private MachineBook() {}

    static void runtime(@Nullable IJeiRuntime next) {
        runtime = next;
        ProcessJournal.close();
    }

    public static boolean isDrawing(IRecipeLayoutDrawable<?> layout) {
        return isDrawing(layout.getRecipeCategory());
    }

    public static boolean isDrawing(IRecipeCategory<?> category) {
        return category instanceof MachineRecipeCategory;
    }

    /// Keep every visible variant of the server's active program. For example,
    /// knowing it is a copper line does not tell us it is consuming flux right now.
    static boolean program(MachineRecipe.Machine machine, String family, boolean accelerated) {
        return program(machine, List.of(family, family + "_flux", family + "_cell"), accelerated);
    }

    static boolean program(MachineRecipe.Machine machine, List<String> candidates, boolean accelerated) {
        if (candidates.isEmpty() || runtime == null || Minecraft.getInstance().level == null) return false;
        var manager = runtime.getRecipeManager();
        var ids = candidates.stream().map(machine::recipeId).toList();
        var pages = manager.createRecipeLookup(machine.type).get()
                .filter(recipe -> ids.contains(recipe.id())).toList();
        if (pages.isEmpty()) return false;
        var gui = runtime.getGuiRuntime().getRecipesGui();
        // On a small screen the flux alternative might not have a layout yet.
        // Seed the lookup, not just the first screenful of recipes.
        ProcessJournal.fromMachine(accelerated ? ids : List.of(),
                () -> gui.showRecipes(manager.getRecipeCategory(machine.type), pages, List.of()));
        // Keep the visible panel useful even without optional history integration.
        for (var layout : gui.getVisibleRecipeLayouts()) {
            var plate = MachineRecipeCategory.plate(layout);
            if (plate != null && ids.contains(plate.recipe.id())) plate.selectUpgrade(accelerated);
        }
        return true;
    }

    static boolean open(Identifier id) {
        return open(id, page -> {});
    }

    static boolean open(Identifier id, Consumer<ProcessPlate> prepare) {
        if (runtime == null || !Veilmatics.MOD_ID.equals(id.getNamespace())
                || Minecraft.getInstance().level == null) return false;
        var manager = runtime.getRecipeManager();
        for (var machine : MachineRecipe.Machine.values()) {
            if (!id.getPath().startsWith(machine.type.getUid().getPath() + "/")) continue;
            var page = manager.createRecipeLookup(machine.type).get()
                    .filter(candidate -> candidate.id().equals(id)).findFirst().orElse(null);
            if (page == null) return false;
            var gui = runtime.getGuiRuntime().getRecipesGui();
            gui.showRecipes(manager.getRecipeCategory(machine.type), List.of(page), List.of());
            for (var entry : gui.getVisibleRecipeLayouts()) {
                var opened = MachineRecipeCategory.plate(entry);
                if (opened != null && opened.recipe.id().equals(id)) {
                    prepare.accept(opened);
                    return true;
                }
            }
            return false;
        }
        return false;
    }
}
