package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import io.github.tki_sor.veilmatics.client.WorkshopNotices;
import io.github.tki_sor.veilmatics.client.WorkshopVitals;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Keep NeoForge's separate named layers, camera player, original visibility
/// rules, side heights and vanilla damage clock. Only their paint is replaced.
@Mixin(Hud.class)
abstract class VitalsMixin {
    @Shadow public int leftHeight;
    @Shadow public int rightHeight;
    @Shadow protected abstract LivingEntity getPlayerVehicleWithHealth();
    @Shadow protected abstract int getVehicleMaxHearts(LivingEntity mount);

    @Inject(method = "extractEffects", at = @At("HEAD"))
    private void veilmatics$effects(GuiGraphicsExtractor g, CallbackInfo ci) {
        WorkshopNotices.beginEffects(g);
    }

    // Move both native frame variants and NeoForge's extractHudIcon callback
    // together. The first two int locals are the benefit/harm counters.
    @Inject(method = "extractEffects", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/effect/MobEffectInstance;isAmbient()Z"))
    private void veilmatics$badge(GuiGraphicsExtractor g, CallbackInfo ci,
            @Local(ordinal = 2) LocalIntRef x, @Local(ordinal = 3) LocalIntRef y) {
        y.set(WorkshopNotices.badgeY(x.get(),y.get()));
        x.set(WorkshopNotices.badgeX(x.get()));
    }

    @ModifyArg(method = "extractEffects", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private Identifier veilmatics$effectFrame(Identifier original) {
        return WorkshopNotices.frame(original);
    }

    @Inject(method = "extractHearts", at = @At("HEAD"), cancellable = true)
    private void veilmatics$life(GuiGraphicsExtractor g, Player player, int left, int top,
            int lineSpacing, int regenIndex, float max, int health, int previous,
            int bonus, boolean blink, CallbackInfo ci) {
        WorkshopVitals.health(g, player, left, top, health, previous, bonus);
        // Absorption and boosted maximum health fit in one instrument.
        leftHeight = g.guiHeight() - top + 10;
        ci.cancel();
    }

    @Inject(method = "extractArmor", at = @At("HEAD"), cancellable = true)
    private static void veilmatics$armor(GuiGraphicsExtractor g, Player player,
            int row, int rows, int spacing, int left, CallbackInfo ci) {
        WorkshopVitals.armor(g, left, row, player.getArmorValue());
        ci.cancel();
    }

    @Inject(method = "extractFood", at = @At("HEAD"), cancellable = true)
    private void veilmatics$food(GuiGraphicsExtractor g, Player player,
            int row, int right, CallbackInfo ci) {
        WorkshopVitals.food(g, player, row, right);
        ci.cancel();
    }

    @Inject(method = "extractVehicleHealth", at = @At("HEAD"), cancellable = true)
    private void veilmatics$ride(GuiGraphicsExtractor g, CallbackInfo ci) {
        LivingEntity ride = getPlayerVehicleWithHealth();
        if (ride == null || getVehicleMaxHearts(ride) <= 0) return;
        WorkshopVitals.mount(g, ride, g.guiHeight() - rightHeight);
        rightHeight += 10;
        ci.cancel();
    }

    // extractAirBubbles also schedules sounds, resets pop state and updates
    // rightHeight. Draw after its fluid test, never cancel the method itself.
    @Inject(method = "extractAirBubbles", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Hud;getAirBubbleYLine(II)I"))
    private void veilmatics$air(GuiGraphicsExtractor g, Player player,
            int count, int row, int right, CallbackInfo ci) {
        WorkshopVitals.air(g, player, row, right);
    }

    @WrapWithCondition(method = "extractAirBubbles", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private boolean veilmatics$hideBubbles(GuiGraphicsExtractor g, GuiPipeline pipeline,
            Identifier sprite, int x, int y, int width, int height) {
        return false;
    }

    @WrapWithCondition(method = "extractExperienceLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractExperienceLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"))
    private boolean veilmatics$level(GuiGraphicsExtractor g, Font font, int level) {
        WorkshopVitals.level(g, level);
        return false;
    }
}
