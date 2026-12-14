package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.tki_sor.veilmatics.client.FrontierSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractScrollArea.class)
abstract class MenuScrollMixin {
    // Use the exact coordinates supplied by vanilla, including resized lists.
    @WrapWithCondition(method = {"extractScrollbar", "extractBackground"}, require = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private boolean veilmatics$scroll(GuiGraphicsExtractor g, GuiPipeline pipeline, Identifier sprite,
                                       int x, int y, int w, int h) {
        if (!((Object) this instanceof AbstractSelectionList<?> list) || !FrontierSkin.controls(list) || w < 5) return true;
        if (y == list.getY() && h == list.getHeight()) {
            g.fill(x, y, x + w, y + h, 0xff130f11);
            g.fill(x + w - 1, y, x + w, y + h, 0xff483c34);
        } else {
            int mid = y + h / 2;
            boolean hot = g.mouseX() >= x && g.mouseX() < x + w && g.mouseY() >= y && g.mouseY() < y + h;
            g.fill(x, y, x + w - 1, y + h, hot ? 0xffdc9558 : 0xff88674f);
            g.fill(x, y, x + w - 1, y + 1, hot ? 0xffffe4b2 : 0xffd9aa75);
            for (int i = -2; i <= 2; i += 2) g.fill(x + 1, mid + i, x + w - 2, mid + i + 1, 0xff513a30);
        }
        return false;
    }
}
