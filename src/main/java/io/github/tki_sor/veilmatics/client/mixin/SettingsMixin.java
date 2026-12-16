package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.SettingsList;
import io.github.tki_sor.veilmatics.client.SettingsTabs;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OptionsScreen.class)
abstract class SettingsMixin extends Screen implements SettingsTabs.Root {
    @Shadow @Final private HeaderAndFooterLayout layout;
    @Unique private SettingsTabs veilmatics$tabs;
    @Unique private final Map<Class<?>, SettingsList.Anchor> veilmatics$positions = new HashMap<>();

    @Override public Map<Class<?>, SettingsList.Anchor> veilmatics$positions() { return veilmatics$positions; }

    protected SettingsMixin(Component title) { super(title); }

    @Override
    public SettingsTabs veilmatics$tabs() { return veilmatics$tabs; }

    @Inject(method = "init", at = @At("HEAD"))
    private void veilmatics$initTabs(CallbackInfo ci) {
        if (!minecraft.isDemo()) {
            veilmatics$tabs = new SettingsTabs(layout, (OptionsScreen) (Object) this, 0, minecraft.gui::setScreen);
        }
    }

    @Inject(method = "openScreenButton", at = @At("HEAD"), cancellable = true)
    private void veilmatics$language(Component label, Supplier<Screen> target, CallbackInfoReturnable<Button> ci) {
        if (veilmatics$tabs != null && label.equals(Component.translatable("options.language"))) {
            ci.setReturnValue(veilmatics$tabs.language(layout));
        }
    }

    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void veilmatics$cancelLanguage(CallbackInfo ci) {
        if (veilmatics$tabs != null && veilmatics$tabs.cancelLanguage()) ci.cancel();
    }

    @Inject(method = "repositionElements", at = @At("RETURN"))
    private void veilmatics$group(CallbackInfo ci) {
        if (veilmatics$tabs == null) return;
        veilmatics$tabs.arrange(this, layout, null);
    }
}
