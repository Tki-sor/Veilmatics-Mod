package io.github.tki_sor.veilmatics.client.mixin;

import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(Options.class)
abstract class NarratorDefaultMixin {
    /// Change the native default before options.txt loads; explicit settings still win.
    @ModifyArg(method = "<init>", index = 2,
            slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=options.accessibility.narrator_hotkey"),
                    to = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;narratorHotkey:Lnet/minecraft/client/OptionInstance;")),
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/OptionInstance;createBoolean(Ljava/lang/String;Lnet/minecraft/client/OptionInstance$TooltipSupplier;Z)Lnet/minecraft/client/OptionInstance;"))
    private static boolean veilmatics$disableNarratorHotkeyByDefault(boolean vanillaDefault) {
        return false;
    }
}
