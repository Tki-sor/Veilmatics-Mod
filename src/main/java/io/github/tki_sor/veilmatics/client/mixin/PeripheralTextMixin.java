package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractTextAreaWidget;
import net.minecraft.client.gui.screens.telemetry.TelemetryEventWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractTextAreaWidget.class)
abstract class PeripheralTextMixin {
    @Inject(method="extractBackground",at=@At("HEAD"),cancellable=true)
    private void veilmatics$telemetry(GuiGraphicsExtractor g,CallbackInfo ci) {
        if (!((Object)this instanceof TelemetryEventWidget widget) || !FrontierSkin.controls()) return;
        g.fill(widget.getX(),widget.getY(),widget.getRight(),widget.getBottom(),
                widget.isFocused() ? 0xffd7a363 : 0xff44777c);
        g.fill(widget.getX()+1,widget.getY()+1,widget.getRight()-1,widget.getBottom()-1,0xff0b1e29);
        ci.cancel();
    }
}
