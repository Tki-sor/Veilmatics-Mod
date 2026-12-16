package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.WindStroke;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Non-ticking spindle. Late observers use the same world time and rotor origin
/// as the first observer. A meter preview never starts the shaft.
public final class RidgeDrive extends EnergyBuffer {
    private final WindStroke rotor = new WindStroke();

    RidgeDrive(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public WindStroke rotor() { return rotor; }

    static void delivered(ServerLevel level, BlockPos pos, boolean stroke) {
        if (level.getBlockEntity(pos) instanceof RidgeDrive drive
                && drive.rotor.drive(level.getGameTime(), level.isRaining(), stroke, RidgeTurbineBlock.wide(drive.getBlockState()))) {
            var state = drive.getBlockState();
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
    }

    static void checkBrake(ServerLevel level, BlockPos pos, BlockState state) {
        if (TransportBlockEntity.present(level, pos) instanceof RidgeDrive drive
                && drive.rotor.loaded(level.getGameTime()) && level.hasNeighborSignal(pos)
                && drive.rotor.brake(level.getGameTime())) {
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (rotor.epoch() >= 0) {
            output.putLong("spin", rotor.epoch());
            output.putInt("hub", rotor.packet());
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        rotor.restore(input.getLongOr("spin", -1L), input.getIntOr("hub", 0));
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        if (rotor.epoch() >= 0) {
            tag.putLong("spin", rotor.epoch());
            tag.putInt("hub", rotor.packet());
        }
        return tag;
    }
}
