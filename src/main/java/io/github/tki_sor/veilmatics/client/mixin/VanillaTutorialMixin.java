package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.tutorial.Tutorial;
import net.minecraft.client.tutorial.TutorialStepInstance;
import net.minecraft.client.tutorial.TutorialSteps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Tutorial.class)
abstract class VanillaTutorialMixin {
    /// Run the native no-op step without changing the saved tutorial preference.
    @WrapOperation(method = {"start", "setStep"}, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/tutorial/TutorialSteps;create(Lnet/minecraft/client/tutorial/Tutorial;)Lnet/minecraft/client/tutorial/TutorialStepInstance;"))
    private TutorialStepInstance veilmatics$skipVanillaTutorial(TutorialSteps step, Tutorial tutorial,
                                                               Operation<TutorialStepInstance> original) {
        return original.call(TutorialSteps.NONE, tutorial);
    }
}
