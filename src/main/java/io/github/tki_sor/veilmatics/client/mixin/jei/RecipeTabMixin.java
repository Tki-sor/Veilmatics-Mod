package io.github.tki_sor.veilmatics.client.mixin.jei;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import mezz.jei.api.gui.drawable.IDrawable;
import io.github.tki_sor.veilmatics.client.jei.ProcessDesk;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.RecipeGuiTab", remap = false)
abstract class RecipeTabMixin {
    @WrapWithCondition(method = "draw", require = 0, at = @At(value = "INVOKE",
            target = "Lmezz/jei/api/gui/drawable/IDrawable;draw(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"))
    private boolean veilmatics$finish(IDrawable tab, GuiGraphicsExtractor g, int x, int y,
            @Local(argsOnly = true) boolean selected) {
        var desk = ProcessDesk.current();
        if (desk == null) return true;
        desk.tab(g,x,y,tab.getWidth(),tab.getHeight(),selected);
        return false;
    }
}
