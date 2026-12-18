package io.github.tki_sor.veilmatics.client.jei;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.List;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.ICodecHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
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
        this.title = switch (machine) {
            case PUMPING -> MachineRecipe.text("pump.title");
            case MINING -> MachineRecipe.text("mining.title");
            case THERMAL -> MachineRecipe.text("thermal.title");
            case STONE_WIRE -> MachineRecipe.text("stone_wire.title");
            case CLAY_WASH -> MachineRecipe.text("paper_floor.wet_processing");
            case SHAFT_FIRING -> MachineRecipe.text("shaft_firing.title");
            case CARBONIZATION -> MachineRecipe.text("stoker.supply");
            case LUNAR -> MachineRecipe.text("luna.title");
            case POWER_GRID -> MachineRecipe.text("grid.title");
            case INTERLOCK -> MachineRecipe.text("interlock.title");
            case KITTING -> MachineRecipe.text("kit.title");
            case WAREHOUSING -> MachineRecipe.text("crane.warehouse_title");
            default -> new ItemStack(machine.blockItem()).getHoverName();
        };
        this.stamp = ProcessStamps.forMachine(machine);
        this.layout = ProcessLayout.of(machine);
        this.bucket = bucket;
    }

    ProcessDesk desk() {
        return switch (machine) {
            case ELECTROLYSIS, ASSEMBLY, INTERLOCK, POWER_GRID, ANALYSIS -> ProcessDesk.CURRENT;
            case CLAY_WASH, WASHING, PUMPING, CRYSTALLIZING, FORESTRY, PLATING, WATER_EXCHANGE, POLISHING, REFLUX, CONDENSING -> ProcessDesk.WATER;
            case SHAFT_FIRING, CASTING, GLASSWORKS, ALLOYING, CARBONIZATION, BLAST, LAVA_BUCKETING, STEAM_POWER, THERMAL -> ProcessDesk.FORGE;
            case STONE_WIRE, PRESS, ROLLING, WIREWORK, GEARWORK, SALVAGE, RESAW, MINING, CONVEYING, KITTING, WAREHOUSING -> ProcessDesk.MILL;
            case INFUSION, RESONANCE, CELL_POWER, LUNAR -> ProcessDesk.MOON;
        };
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

    /// JEI's default content matcher cannot encode a layout with only retained
    /// fittings, and two stations can share the same ingredients. Persist our
    /// exact ID; restore only a live recipe in this category. Keep older saves
    /// that used the ingredient matcher readable.
    @Override
    public Codec<MachineRecipe> getCodec(ICodecHelper helper, IRecipeManager manager) {
        Codec<MachineRecipe> byId = Identifier.CODEC.comapFlatMap(id ->
                manager.createRecipeLookup(machine.type).get()
                        .filter(recipe -> recipe.id().equals(id)).findFirst()
                        .map(DataResult::success)
                        .orElseGet(() -> DataResult.error(() -> "Unknown " + machine.type.getUid() + " process: " + id)),
                MachineRecipe::id);
        return byId.withAlternative(IRecipeCategory.super.getCodec(helper, manager));
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipe recipe, IFocusGroup focuses) {
        layout.slots(builder, recipe, bucket);
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder extras, MachineRecipe recipe, IFocusGroup focuses) {
        layout.install(extras, recipe, focuses);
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
