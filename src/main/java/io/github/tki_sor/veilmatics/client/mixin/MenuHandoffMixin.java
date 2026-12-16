package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.PauseLight;
import io.github.tki_sor.veilmatics.client.SettingsTabs;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class MenuHandoffMixin {
    /// Observe the accepted destination only, after any listener redirects or
    /// cancels the request. Opening events alone miss the null (back to game) path.
    @Inject(method = "setScreen", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/client/gui/Gui;screen:Lnet/minecraft/client/gui/screens/Screen;"))
    private void veilmatics$changed(@Nullable Screen next, CallbackInfo ci) {
        var previous = ((Gui) (Object) this).screen();
        PauseLight.switching(previous, next);
        SettingsTabs.switching(previous, next);
    }
}
