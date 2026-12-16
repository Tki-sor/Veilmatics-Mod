package io.github.tki_sor.veilmatics.client.mixin.jei;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.tki_sor.veilmatics.client.jei.ProcessDesk;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.CraftingStations", remap = false)
abstract class RecipeStationMixin {
    @WrapWithCondition(method = "draw", require = 0, at = @At(value = "INVOKE",
            target = "Lmezz/jei/common/gui/elements/ScalableDrawable;draw(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIII)V"))
    private boolean veilmatics$finish(@Coerce Object skin, GuiGraphicsExtractor g, int x, int y, int w, int h) {
        var desk = ProcessDesk.current();
        if (desk == null) return true;
        desk.wing(g,x,y,w,h);
        return false;
    }
}
