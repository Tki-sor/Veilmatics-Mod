package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.PressWorks;
import io.github.tki_sor.veilmatics.client.SightGlass;
import io.github.tki_sor.veilmatics.client.SteamWindows;
import io.github.tki_sor.veilmatics.server.CrystalBedBlock;
import io.github.tki_sor.veilmatics.server.CrystalRetortBlock;
import io.github.tki_sor.veilmatics.server.SteamDuctBlock;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.client.MotorWorks;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class PressStrokeMixin {
    /// Reuse the normal block update. No new block entity, ticker, packets or radius search.
    @Inject(method = "sendBlockUpdated", at = @At("RETURN"))
    private void veilmatics$onPressStep(BlockPos pos, BlockState before, BlockState after, int flags, CallbackInfo ci) {
        if (before.getBlock() != after.getBlock() && (before.getBlock() instanceof CrystalBedBlock
                || after.getBlock() instanceof CrystalBedBlock || before.getBlock() instanceof CrystalRetortBlock
                || after.getBlock() instanceof CrystalRetortBlock))
            CrystalBedBlock.GARDEN.changed((ClientLevel) (Object) this, pos);
        if (after.getBlock() instanceof MechanicalPressBlock && before.is(after.getBlock())
                && !before.getValue(MechanicalPressBlock.PROGRESS).equals(after.getValue(MechanicalPressBlock.PROGRESS))) {
            PressWorks.step((ClientLevel) (Object) this, pos, before, after);
            MotorWorks.crank((ClientLevel) (Object) this, pos, before, after);
        } else if (after.getBlock() instanceof MoonResonatorBlock && before.is(after.getBlock()) && before != after) {
            MotorWorks.crank((ClientLevel) (Object) this, pos, before, after);
        } else if (after.getBlock() instanceof ElectricMotorBlock && before.is(after.getBlock()) && before != after) {
            MotorWorks.step((ClientLevel) (Object) this, pos, before, after);
        } else if (before != after && (before.getBlock() instanceof SteamDuctBlock
                || after.getBlock() instanceof SteamDuctBlock)) {
            SteamWindows.revise((ClientLevel) (Object) this, pos, after);
        } else if (before != after && (before.getBlock() instanceof FluidPipeBlock
                || after.getBlock() instanceof FluidPipeBlock || before.getBlock() instanceof ShuttleValveBlock
                || after.getBlock() instanceof ShuttleValveBlock || before.getBlock() instanceof SaddlePipeBlock
                || after.getBlock() instanceof SaddlePipeBlock)) {
            SightGlass.revise((ClientLevel) (Object) this, pos, before, after);
        }
    }
}
