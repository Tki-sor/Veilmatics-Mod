package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.tki_sor.veilmatics.client.WorkshopFinish;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/// Modern UI handles the Pre event itself, before NeoForge posts Texture.
/// Supply just the missing style on that call. Never change its global settings,
/// positioning, line wrapping, custom item styles or scrolling.
@Pseudo
@Mixin(targets = "icyllis.modernui.mc.neoforge.UIManagerForge", remap = false)
abstract class WorkshopTooltipMixin {
    @ModifyExpressionValue(method = "onRenderTooltipH", require = 0, at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Licyllis/modernui/mc/neoforge/UIManagerForge;sTooltipStyle:Lnet/minecraft/resources/Identifier;"))
    private Identifier veilmatics$tooltip(@Nullable Identifier style) {
        return WorkshopFinish.tooltip(style);
    }
}
