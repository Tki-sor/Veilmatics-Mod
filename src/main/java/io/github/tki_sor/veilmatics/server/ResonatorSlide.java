package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import org.jspecify.annotations.Nullable;

/// The scale is the existing forty-step counter. Only a refusal or an
/// early stop can require an extra update; a stroke travels in the block state.
public final class ResonatorSlide extends EnergyBuffer {
    public enum Brake { FREE, REST, FRONT, RETURN }
    private Brake brake = Brake.FREE;
    private long advanced = -1;
    private int steps;

    ResonatorSlide(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override public void setBlockState(BlockState state) {
        var before = getBlockState();
        super.setBlockState(state);
        if (before == state || !(state.getBlock() instanceof MoonResonatorBlock)
                || before.getBlock() != state.getBlock()) return;
        brake = Brake.FREE;
        advanced = -1;
        if (level == null || state.getValue(MoonResonatorBlock.FACING) != before.getValue(MoonResonatorBlock.FACING))
            return;
        steps = Math.floorMod(state.getValue(MoonResonatorBlock.PROGRESS)
                - before.getValue(MoonResonatorBlock.PROGRESS), MoonCycle.RESONANCE_STEPS);
        if (steps == 1 || steps == MoonCycle.STEPS_PER_PULSE) advanced = level.getGameTime();
    }

    void observe(ServerLevel level, String phase, boolean reserved) {
        var next = switch (phase) {
            case "full" -> Brake.FRONT;
            case "cell_barrel_full" -> Brake.RETURN;
            default -> Brake.REST;
        };
        if (next == brake) return;
        if (next == Brake.REST && brake == Brake.FREE
                && (reserved || phase.equals("staged") || !live(level.getGameTime()))) return;
        advanced = -1;
        brake = next;
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    public Brake brake() { return brake; }

    public boolean live(long now) {
        return advanced >= 0 && advanced <= now && now - advanced < MoonCycle.RESONANCE_TICKS;
    }

    public int steps() { return steps; }
    public long advanced() { return advanced; }

    @Override public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return brake == Brake.FREE ? null : ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        if (brake != Brake.FREE) tag.putByte("slide", (byte) brake.ordinal());
        return tag;
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        advanced = -1;
        brake = switch (input.getByteOr("slide", (byte) 0)) {
            case 1 -> Brake.REST;
            case 2 -> Brake.FRONT;
            case 3 -> Brake.RETURN;
            default -> Brake.FREE;
        };
    }
}
