package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSelectionList.class)
abstract class MenuListMixin {
    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void veilmatics$list(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!FrontierSkin.controls()) return;
        AbstractWidget list = (AbstractWidget) (Object) this;
        g.fill(list.getX(), list.getY(), list.getRight(), list.getBottom(), 0x99051621);
        ci.cancel();
    }

    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void veilmatics$trim(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!FrontierSkin.controls()) return;
        AbstractWidget list = (AbstractWidget) (Object) this;
        g.fill(list.getX(), list.getY() - 1, list.getRight(), list.getY(), 0xff386066);
        g.fill(list.getX(), list.getBottom(), list.getRight(), list.getBottom() + 1, 0xff386066);
        ci.cancel();
    }
}
