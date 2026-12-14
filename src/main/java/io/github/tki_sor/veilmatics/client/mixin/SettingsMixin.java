package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.SettingsTabs;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(OptionsScreen.class)
abstract class SettingsMixin extends Screen implements SettingsTabs.Host {
    @Shadow @Final private HeaderAndFooterLayout layout;
    @Unique private final AbstractWidget[] veilmatics$grid = new AbstractWidget[10];
    @Unique private SettingsTabs veilmatics$tabs;

    protected SettingsMixin(Component title) { super(title); }

    @Override
    public SettingsTabs veilmatics$tabs() { return veilmatics$tabs; }

    @Inject(method = "init", at = @At("HEAD"))
    private void veilmatics$initTabs(CallbackInfo ci) {
        if (!minecraft.isDemo()) {
            veilmatics$tabs = new SettingsTabs(layout, (OptionsScreen) (Object) this, 0, minecraft.gui::setScreen);
        }
    }

    // Four category links moved to the tab bar. Use those slots for live game switches.
    @ModifyArg(method = "init", index = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/layouts/GridLayout$RowHelper;addChild(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"))
    private LayoutElement veilmatics$quick(LayoutElement original) {
        if (minecraft.isDemo() || !(original instanceof Button button)
                || !(button.getMessage().getContents() instanceof TranslatableContents label)) return original;
        var o = minecraft.options;
        int slot = switch (label.getKey()) {
            case "options.controls" -> 0;
            case "options.accessibility" -> 1;
            case "options.video" -> 2;
            case "options.sounds" -> 3;
            case "options.skinCustomisation" -> 4;
            case "options.language" -> 5;
            case "options.chat" -> 6;
            case "options.resourcepack" -> 7;
            case "options.telemetry" -> 8;
            case "options.credits_and_attribution" -> 9;
            default -> -1;
        };
        if (slot < 0) return original;
        AbstractWidget widget = switch (label.getKey()) {
            case "options.sounds" -> o.showSubtitles().createButton(o);
            case "options.video" -> o.showAutosaveIndicator().createButton(o);
            case "options.controls" -> o.autoJump().createButton(o);
            case "options.accessibility" -> o.toggleSprint().createButton(o);
            default -> button;
        };
        veilmatics$grid[slot] = widget;
        return widget;
    }

    @Inject(method = "repositionElements", at = @At("RETURN"))
    private void veilmatics$group(CallbackInfo ci) {
        if (veilmatics$tabs == null) return;
        veilmatics$tabs.arrange(this, layout, veilmatics$grid, null);
    }
}
