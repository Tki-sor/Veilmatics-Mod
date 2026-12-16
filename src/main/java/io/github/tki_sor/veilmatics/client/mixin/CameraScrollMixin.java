package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.client.CameraController;
import io.github.tki_sor.veilmatics.client.WorkshopPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.ScrollWheelHandler;
import org.joml.Vector2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
abstract class CameraScrollMixin {
    @Unique private final ScrollWheelHandler veilmatics$layerScroll = new ScrollWheelHandler();

    // This world-only call receives the player's wheel sensitivity and discrete-scroll setting,
    // but runs before vanilla rounds away fractions and dispatches NeoForge's scroll event.
    @WrapOperation(method = "onScroll", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/ScrollWheelHandler;onMouseScroll(DD)Lorg/joml/Vector2i;"))
    private Vector2i veilmatics$scrollCamera(ScrollWheelHandler wheel, double x, double y, Operation<Vector2i> original) {
        if (y == 0 || !Double.isFinite(y) || !CameraController.controlsActive())
            return original.call(wheel, x, y);
        // The same Ctrl modifier that starts the belt drag normally passes
        // the wheel to the hotbar. Do not change the material mid-stroke.
        boolean dragging = CameraController.planning() && WorkshopPlan.draggingBelt();
        if (!dragging && (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL))) return original.call(wheel, x, y);
        if (dragging || CameraController.planning() && (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT))) {
            int layers = veilmatics$layerScroll.onMouseScroll(0, y).y;
            CameraController.scrollLayer(layers, Minecraft.getInstance().level);
        } else {
            CameraController.zoom(y);
        }
        return new Vector2i();
    }
}
