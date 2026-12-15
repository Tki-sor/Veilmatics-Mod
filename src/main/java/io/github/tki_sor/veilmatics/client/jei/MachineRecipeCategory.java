package io.github.tki_sor.veilmatics.client.jei;

import java.util.List;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// One JEI layout per diagram. JEI remains in charge of slots, category filters,
/// bookmarks, recipe history and input capture; we supply the workshop drawing.
final class MachineRecipeCategory implements IRecipeCategory<MachineRecipe> {
    private final MachineRecipe.Machine machine;
    private final Component title;
    private final IDrawable stamp;
    private final ProcessLayout layout;
    private final long bucket;

    MachineRecipeCategory(MachineRecipe.Machine machine, long bucket) {
        this.machine = machine;
        this.title = new ItemStack(machine.blockItem()).getHoverName();
        this.stamp = ProcessStamps.forMachine(machine);
        this.layout = ProcessLayout.of(machine);
        this.bucket = bucket;
    }

    @Override public IRecipeType<MachineRecipe> getRecipeType() { return machine.type; }
    @Override public Component getTitle() { return title; }
    @Override public int getWidth() { return 204; }
    @Override public int getHeight() { return 122; }
    @Override public boolean needsRecipeBorder() { return false; }
    @Override public IDrawable getIcon() { return stamp; }
    @Override public Identifier getIdentifier(MachineRecipe recipe) { return recipe.id(); }

    @Override
    public List<Identifier> getSourceRecipeIds(MachineRecipe recipe) {
        // A stable bookmark ID, not a Minecraft datapack recipe.
        return List.of();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipe recipe, IFocusGroup focuses) {
        layout.slots(builder, recipe, bucket);
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder extras, MachineRecipe recipe, IFocusGroup focuses) {
        ProcessJournal.revisit(layout.install(extras, recipe, focuses));
    }

    @Override
    public void draw(MachineRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor g, double x, double y) {
        layout.draw(g, recipe);
    }

    static @Nullable ProcessPlate plate(IRecipeLayoutDrawable<?> layout) {
        if (!(layout.getRecipeCategory() instanceof MachineRecipeCategory)) return null;
        for (var widget : layout.getWidgets()) if (widget instanceof ProcessPlate page) return page;
        return null;
    }
}
