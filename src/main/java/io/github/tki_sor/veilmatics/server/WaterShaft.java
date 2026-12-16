package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import org.jspecify.annotations.Nullable;

/// Only the inlet that paid for a completed stroke belongs on the display packet.
final class WaterShaft {
    private static final Direction[] SIDES = Direction.values();

    private WaterShaft() {}

    static @Nullable Direction find(ServerLevel level, BlockPos machine) {
        for (var side : SIDES) {
            var state = PowerCableBlock.loaded(level, machine.relative(side));
            if (state == null || !state.is(ContentRegistry.SHAFT.get()) && !state.is(ContentRegistry.WATER_WHEEL.get())
                    && !state.is(ContentRegistry.SHAFT_ELBOW.get()) && !state.is(ContentRegistry.SHAFT_CLUTCH.get()))
                continue;
            if (MechanicalPressBlock.waterShaft(level, machine, side) == MechanicalPressBlock.Drive.RUNNING)
                return side;
        }
        return null;
    }

    static void write(CompoundTag tag, @Nullable Direction side) {
        if (side != null) tag.putByte("water_side", (byte) side.get3DDataValue());
    }

    static @Nullable Direction read(ValueInput input) {
        int direction = input.getByteOr("water_side", (byte) -1);
        return direction < 0 || direction >= SIDES.length ? null : Direction.from3DDataValue(direction);
    }
}
