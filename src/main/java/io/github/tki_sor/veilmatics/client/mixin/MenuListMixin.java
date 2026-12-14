package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSkin;
import io.github.tki_sor.veilmatics.client.SettingsTabs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.OptionsList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSelectionList.class)
abstract class MenuListMixin {
    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void veilmatics$list(GuiGraphicsExtractor g, CallbackInfo ci) {
        AbstractWidget list = (AbstractWidget) (Object) this;
        if (!FrontierSkin.controls(list)) return;
        // The settings page paints a continuous surface under its own scrolling rows.
        if (!(list instanceof OptionsList && Minecraft.getInstance().gui.screen() instanceof SettingsTabs.Host host
                && host.veilmatics$hasTabs())) {
            g.fill(list.getX(), list.getY(), list.getRight(), list.getBottom(), 0xb0221c1d);
        }
        ci.cancel();
    }

    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void veilmatics$trim(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (FrontierSkin.controls((AbstractWidget) (Object) this)) ci.cancel();
    }
}
