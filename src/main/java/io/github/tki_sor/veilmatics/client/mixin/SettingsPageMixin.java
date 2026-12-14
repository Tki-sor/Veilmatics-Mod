package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.SettingsTabs;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(OptionsSubScreen.class)
abstract class SettingsPageMixin implements SettingsTabs.Host {
    @Shadow @Final public HeaderAndFooterLayout layout;
    @Shadow protected OptionsList list;
    @Unique private OptionsScreen veilmatics$root;
    @Unique private int veilmatics$section;
    @Unique private Screen veilmatics$destination;

    @Override
    public void veilmatics$attach(OptionsScreen root, int index) {
        veilmatics$root = root;
        veilmatics$section = index;
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void veilmatics$tabs(CallbackInfo ci) {
        if (veilmatics$root == null) return;
        SettingsTabs.main(layout, veilmatics$root, veilmatics$section, next -> {
            veilmatics$destination = next;
            try {
                ((Screen) (Object) this).onClose();
            } finally {
                veilmatics$destination = null;
            }
        });
    }

    @Inject(method = "init", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/options/OptionsSubScreen;addFooter()V"))
    private void veilmatics$video(CallbackInfo ci) {
        if (veilmatics$section == 1 && list != null) SettingsTabs.video(layout, list);
    }

    @Inject(method = "repositionElements", at = @At("RETURN"))
    private void veilmatics$title(CallbackInfo ci) {
        if (veilmatics$section < 2) return;
        layout.visitWidgets(widget -> {
            if (widget instanceof net.minecraft.client.gui.components.StringWidget && widget.getY() < 40)
                widget.setY(36);
        });
    }

    // Preserve onClose (including fullscreen changes and pending slider values).
    @ModifyArg(method = "onClose", index = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private Screen veilmatics$next(Screen original) {
        return veilmatics$destination == null ? original : veilmatics$destination;
    }
}
