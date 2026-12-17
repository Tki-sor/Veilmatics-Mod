package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.KitScreen;
import io.github.tki_sor.veilmatics.server.AssemblyProgram;
import java.util.Optional;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.transfer.IRecipeTransferContext;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;
import org.jspecify.annotations.Nullable;

/// Same assembly page, different work surface: at a picking bench the +
/// signs the order, not the tool head. Never handle an ordinary workbench.
record OrderTransfer(IRecipeTransferHandlerHelper helper)
        implements IRecipeTransferHandler<CraftingMenu, MachineRecipe> {
    @Override public Class<CraftingMenu> getContainerClass() { return CraftingMenu.class; }
    @Override public Optional<MenuType<CraftingMenu>> getMenuType() { return Optional.of(MenuType.CRAFTING); }
    @Override public IRecipeType<MachineRecipe> getRecipeType() { return MachineRecipe.Machine.KITTING.type; }

    private record Label(Component text) implements IRecipeTransferError {
        @Override public Type getType() { return Type.COSMETIC; }
        @Override public int getButtonHighlightColor() { return 0x7062CFBC; }
        @Override public void getTooltip(ITooltipBuilder tooltip) { tooltip.add(text); }
    }

    @Override public @Nullable IRecipeTransferError transferRecipe(
            IRecipeTransferContext<MachineRecipe, CraftingMenu> context, boolean execute) {
        if (!(context.getScreen() instanceof KitScreen bench) || bench.getMenu() != context.getContainer())
            return helper.createInternalError();
        var recipe = context.getRecipe();
        var page = recipe.id().getPath();
        if (!page.startsWith("kitting/") || recipe.outputs().size() != 1) return helper.createInternalError();
        var product = recipe.outputs().getFirst();
        var item = product.alternatives().getFirst().asItem();
        int units = product.count();
        if (context.isMaxTransfer() && units > 0)
            units *= Math.max(1, item.getDefaultInstance().getMaxStackSize() / units);
        var row = AssemblyProgram.order(item, page.substring("kitting/".length()), units);
        if (row == null) return helper.createInternalError();
        var ticket = bench.endorse(row, execute);
        if (!ticket.ready()) return helper.createUserErrorWithTooltip(ticket.note());
        return execute ? null : new Label(ticket.note());
    }
}
