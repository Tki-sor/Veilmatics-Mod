package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.ResearchClient;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.server.AssemblyProgram;
import io.github.tki_sor.veilmatics.server.Manufacturing;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortStencil;
import java.util.Optional;
import mezz.jei.api.recipe.transfer.IRecipeTransferContext;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.MenuType;
import org.jspecify.annotations.Nullable;

/// JEI's + button loads a die on the real, empty station. Never ask its
/// inventory manager to move the player's personal items onto the table.
record KittingTransfer(IRecipeTransferHandlerHelper helper)
        implements IRecipeTransferHandler<MachinePortsMenu, MachineRecipe> {
    @Override public Class<MachinePortsMenu> getContainerClass() { return MachinePortsMenu.class; }
    @Override public Optional<MenuType<MachinePortsMenu>> getMenuType() { return Optional.of(MachinePortsMenu.TYPE); }
    @Override public IRecipeType<MachineRecipe> getRecipeType() { return MachineRecipe.Machine.KITTING.type; }

    @Override public @Nullable IRecipeTransferError transferRecipe(
            IRecipeTransferContext<MachineRecipe, MachinePortsMenu> context, boolean execute) {
        var menu = context.getContainer();
        if (menu.machine() != PortStencil.LOCATOR && menu.machine() != PortStencil.JIG)
            return helper.createInternalError();
        var state = menu.assemblyState();
        if (!menu.editable() || state != AssemblyProgram.State.READY)
            return helper.createUserErrorWithTooltip(KittingPlate.label(!menu.editable() ? "reach" : switch (state) {
                case MISSING -> "mount";
                case BUSY -> "clear";
                default -> "reach";
            }));
        var result = context.getRecipe().outputs().getFirst();
        var product = result.alternatives().getFirst().asItem();
        var tech = TechTree.forItem(product);
        if (tech != null && !ResearchClient.view().known(tech.id()))
            return helper.createUserErrorWithTooltip(Manufacturing.requires(tech));
        String path = context.getRecipe().id().getPath();
        if (!path.startsWith("kitting/")) return helper.createInternalError();
        int action = menu.requestAssembly(product, path.substring("kitting/".length()));
        var mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.player == null || mc.player.containerMenu != menu || action < 0)
            return helper.createInternalError();
        if (execute) mc.gameMode.handleInventoryButtonClick(menu.containerId, action);
        return null;
    }
}
