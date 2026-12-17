package io.github.tki_sor.veilmatics.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;

/// The public face of a part's travel ticket. Never send a warehouse
/// position, the receiving laboratory or any part of a player's ledger.
public enum DispatchSlip {
    NONE, SAMPLE, KIT;

    static void stamp(CompoundTag packet, boolean sample, boolean kit) {
        if (sample || kit) packet.putByte("slip", (byte) (sample ? 1 : 2));
    }

    static DispatchSlip read(ValueInput packet) {
        return switch (packet.getByteOr("slip", (byte) 0)) {
            case 1 -> SAMPLE;
            case 2 -> KIT;
            default -> NONE;
        };
    }
}
