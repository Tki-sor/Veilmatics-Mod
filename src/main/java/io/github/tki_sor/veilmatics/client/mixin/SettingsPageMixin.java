package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.tki_sor.veilmatics.client.SettingsList;
import io.github.tki_sor.veilmatics.client.SettingsTabs;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(OptionsSubScreen.class)
abstract class SettingsPageMixin implements SettingsTabs.Page {
    @Shadow @Final public HeaderAndFooterLayout layout;
    @Shadow @Final protected Screen lastScreen;
    @Shadow @Final protected Options options;
    @Shadow protected OptionsList list;
    @Unique private OptionsScreen veilmatics$root;
    @Unique private int veilmatics$section;
    @Unique private Screen veilmatics$destination;
    @Unique private SettingsTabs veilmatics$tabs;

    @Override
    public SettingsTabs veilmatics$tabs() { return veilmatics$tabs; }

    @Override
    public void veilmatics$attach(OptionsScreen root, int index) {
        veilmatics$root = root;
        veilmatics$section = index;
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void veilmatics$initTabs(CallbackInfo ci) {
        Screen screen = (Screen) (Object) this;
        veilmatics$tabs = veilmatics$root == null
                ? SettingsTabs.child(layout, screen, lastScreen, this::veilmatics$leave)
                : new SettingsTabs(layout, veilmatics$root, veilmatics$section, this::veilmatics$leave);
    }

    @Unique
    private void veilmatics$leave(Screen next) {
        veilmatics$destination = next;
        try {
            ((Screen) (Object) this).onClose();
        } finally {
            veilmatics$destination = null;
        }
    }

    @WrapOperation(method = "addContents", at = @At(value = "NEW", target = "net/minecraft/client/gui/components/OptionsList"))
    private OptionsList veilmatics$list(Minecraft mc, int width, OptionsSubScreen screen, Operation<OptionsList> original) {
        return veilmatics$tabs != null ? new SettingsList(mc, width, screen) : original.call(mc, width, screen);
    }

    // Let vanilla find the narrator here, before it checks speech support and binds the hotkey.
    @Inject(method = "addContents", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/gui/screens/options/OptionsSubScreen;addOptions()V"))
    private void veilmatics$accessibility(CallbackInfo ci) {
        if (!(list instanceof SettingsList settings)) return;
        if ((Object) this instanceof VideoSettingsScreen) {
            // Extend Preferences without adding another stop to the video section bar.
            settings.addSmall(Stream.of(
                    options.highContrast(), options.highContrastBlockOutline(),
                    options.hideLightningFlash(), options.panoramaSpeed(),
                    options.bobView(), options.screenEffectScale(),
                    options.fovEffectScale(), options.damageTiltStrength())
                    .filter(option -> settings.findOption(option) == null)
                    .toArray(OptionInstance<?>[]::new));
            var contrast = settings.findOption(options.highContrast());
            if (contrast != null && !Minecraft.getInstance().getResourcePackRepository().getAvailableIds().contains("high_contrast")) {
                contrast.active = false;
                contrast.setTooltip(Tooltip.create(Component.translatable("options.accessibility.high_contrast.error.tooltip")));
            }
        } else if ((Object) this instanceof SoundOptionsScreen && settings.findOption(options.narrator()) == null) {
            settings.addBig(options.narrator());
        } else if ((Object) this instanceof ControlsScreen && settings.findOption(options.narratorHotkey()) == null) {
            settings.addBig(options.narratorHotkey());
        }
    }

    @Inject(method = "init", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/options/OptionsSubScreen;addFooter()V"))
    private void veilmatics$anchors(CallbackInfo ci) {
        if (list instanceof SettingsList settings) veilmatics$tabs.video(layout, settings);
    }

    @Inject(method = "repositionElements", at = @At("RETURN"))
    private void veilmatics$position(CallbackInfo ci) {
        if (list instanceof SettingsList settings) {
            // The Controls link returns to the same Accessibility screen, reusing its widgets.
            if ((Object) this instanceof AccessibilityOptionsScreen) {
                settings.resetOption(options.narratorHotkey());
                settings.resetOption(options.narrator());
            }
            veilmatics$tabs.arrange((Screen) (Object) this, layout, settings);
        }
    }

    // Preserve onClose (including fullscreen changes and pending slider values).
    @ModifyArg(method = "onClose", index = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private Screen veilmatics$next(Screen original) {
        return veilmatics$destination == null ? original : veilmatics$destination;
    }
}
