package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.PlacementAck;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class PlacementAckMixin implements PlacementAck.SequenceSource {
    @Shadow @Final private BlockStatePredictionHandler blockStatePredictionHandler;

    @Override
    public int veilmatics$currentSequence() {
        return blockStatePredictionHandler.currentSequence();
    }

    @Inject(method = "handleBlockChangedAck", at = @At("RETURN"))
    private void veilmatics$afterReconciliation(int sequence, CallbackInfo ci) {
        PlacementAck.acknowledged((ClientLevel) (Object) this, sequence);
    }
}
