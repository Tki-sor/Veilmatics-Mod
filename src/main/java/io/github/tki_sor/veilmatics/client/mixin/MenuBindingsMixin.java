package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyBindsList.class)
abstract class MenuBindingsMixin {
    @Shadow @Final private KeyBindsScreen keyBindsScreen;

    @ModifyReturnValue(method = "getRowWidth", at = @At("RETURN"))
    private int veilmatics$fit(int width) {
        var list = (KeyBindsList) (Object) this;
        if (list.getClass() != KeyBindsList.class || !FrontierSkin.themed(keyBindsScreen)) return width;
        // The centered row ends one scrollbar width + 2px before the track.
        // Both button positions and mouse hit testing follow vanilla's row.
        int margin = 2 * list.scrollbarWidth() + 4;
        return Math.min(width, list.getWidth() - 2 * margin);
    }
}
