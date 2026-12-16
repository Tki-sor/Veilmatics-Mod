package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.TransferTrayBlock;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

/// A stamped part belongs to its receiver as soon as the press opens.
/// Trace the slide in the receiver's local pixels. Even a side exit goes
/// through the front corner of the die before the part settles on a shoe.
record DieSlide(float x, float y, float z, float yaw, float height, float reach, float down) {
    static DieSlide from(JigTableEntity die, Direction entry, float age, float slide, float landing) {
        Direction face = die.getBlockState().getValue(TransferTrayBlock.FACE);
        Direction across = face.getCounterClockWise(), out = entry.getOpposite();
        var lip = FittingMotion.lip(TransferTrayRenderer.along(out, across), 0,
                TransferTrayRenderer.along(out, face));
        float stamp = slide > 0 ? 1.6F + 4.4F * Math.max(0F, age - 1) / (slide - 1) : 6;
        float lift = slide > 0 ? ease((age - .35F) / 1.45F) : 1;
        float bed = Mth.lerp(lift, PressBridge.seat(1), lip.cargoY(stamp));
        float travel = (age - slide) / (landing - slide);
        float x = lip.cargoX(stamp), z = lip.cargoZ(stamp);
        return new DieSlide(8 + 16 * entry.getStepX() + x * across.getStepX() + z * face.getStepX(), 8 + bed,
                8 + 16 * entry.getStepZ() + x * across.getStepZ() + z * face.getStepZ(), -face.toYRot(),
                FittingMotion.Lip.HEIGHT * Math.max(.02F, lift), ease(travel), ease((travel - .22F) / .78F));
    }

    private static float ease(float t) {
        t = Math.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    float bearing(float heading) {
        return heading + (1 - reach) * Mth.wrapDegrees(yaw - heading);
    }
}
