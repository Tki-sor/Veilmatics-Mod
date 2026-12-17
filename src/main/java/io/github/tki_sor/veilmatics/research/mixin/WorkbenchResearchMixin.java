package io.github.tki_sor.veilmatics.research.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.tki_sor.veilmatics.server.Manufacturing;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/// Vanilla shares this result path between the 2x2 and 3x3 crafting grids.
/// The empty result follows the normal slot sync; no item has been consumed.
@Mixin(CraftingMenu.class)
abstract class WorkbenchResearchMixin {
    @ModifyExpressionValue(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack veilmatics$workbench(ItemStack result, AbstractContainerMenu menu,
                                                  ServerLevel level, Player player) {
        if (result.isEmpty() || player.hasInfiniteMaterials()) return result;
        var tech = Manufacturing.missing(level, result.getItem());
        if (tech == null) return result;
        player.sendOverlayMessage(Manufacturing.requires(tech));
        return ItemStack.EMPTY;
    }
}
