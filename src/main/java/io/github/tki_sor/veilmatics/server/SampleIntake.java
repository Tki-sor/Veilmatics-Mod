package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/// A research delivery endpoint. A free slot is a physical limit; the bill
/// for this item is a second, independent limit, shared with the whole plant.
interface SampleIntake {
    BlockPos getBlockPos();
    int room(ServerLevel level);
    int deficit(ServerLevel level, Item part);

    /// Quote first; commit exactly one sample only after the source releases it.
    boolean receive(ServerLevel level, ItemStack one, boolean commit);

    /// Pending orders can finish unloading after the project is paused.
    /// Physical room is independent of permission to take more from stock.
    default boolean canPark(ServerLevel level) { return room(level) > 0; }

    /// Only an exact outgoing reservation can be parked after a pause.
    boolean receiveFromBelt(ServerLevel level, ItemStack one, boolean commit);
    /// A carousel can choose the nearest pocket; a stationary tray only
    /// needs the sample itself. The source direction never restricts intake.
    default boolean receiveFromBelt(ServerLevel level, ItemStack one, boolean commit, Direction from) {
        return receiveFromBelt(level, one, commit);
    }
}
