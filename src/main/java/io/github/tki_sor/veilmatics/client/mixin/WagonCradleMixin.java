package io.github.tki_sor.veilmatics.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.client.WagonCradle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.AbstractMinecartRenderer;
import net.minecraft.client.renderer.entity.state.MinecartRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractMinecartRenderer.class)
abstract class WagonCradleMixin implements WagonCradle.Carrier {
    @Unique private @Nullable WagonCradle veilmatics$deck;

    @Override
    public WagonCradle veilmatics$cradle() {
        if (veilmatics$deck == null) veilmatics$deck = new WagonCradle();
        return veilmatics$deck;
    }

    @Inject(method = "submitMinecartContents", at = @At("HEAD"), cancellable = true)
    private void veilmatics$showCargo(MinecartRenderState state, BlockModelRenderState models,
                                      PoseStack pose, SubmitNodeCollector out, int light, CallbackInfo info) {
        if (WagonCradle.draw(state, pose, out, light)) info.cancel();
    }
}
