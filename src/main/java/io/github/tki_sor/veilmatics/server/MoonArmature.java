package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

/// The armature has no clock. Its target angle is the negative of the
/// remaining energy: accepting a fresh 20 kJ cell adds exactly one turn.
/// A display never invokes draw(), filters input or inspects either tray.
public final class MoonArmature extends EnergyBuffer {
    private long sampled = Long.MIN_VALUE;
    private int strokeJ, indicatedJ = -1;
    private float tail;

    MoonArmature(BlockPos pos, BlockState state) { super(pos,state); }

    /// Several branches can withdraw on the same tick. One block update
    /// carries their combined stroke, including the sub-4 kJ remainder.
    void deliver(ServerLevel server, long now, int delivered) {
        if (sampled == now) {
            strokeJ = Math.min(PowerWindow.LINE_J, strokeJ + delivered);
            return;
        }
        sampled = now;
        strokeJ = delivered;
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("coil", joules());
        if (level != null && strokeJ > 0 && level.getGameTime() >= sampled
                && level.getGameTime() - sampled < PowerWindow.TICKS) {
            tag.putLong("turn", (sampled << 12) | strokeJ);
        }
        return tag;
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int fresh = input.getIntOr("coil", -1);
        // Disk saves use the unchanged EnergyBuffer keys. Never replay a saved stroke.
        if (fresh < 0) return;
        long mark = input.getLongOr("turn", -1L);
        long time = mark >> 12;
        if (mark >= 0 && time != sampled) {
            tail = remaining(time, 0) + Math.min(PowerWindow.LINE_J, mark & 4095);
            sampled = time;
        } else if (mark < 0) tail = 0;
        indicatedJ = Math.min(Electrical.CELL_BATCH_J, fresh);
    }

    public int indicatedJ() { return indicatedJ < 0 ? joules() : indicatedJ; }

    private float remaining(long now, float partial) {
        if (sampled < 0 || now < sampled) return 0;
        return tail * (1 - Math.clamp((now-sampled+partial) / PowerWindow.TICKS, 0f, 1f));
    }

    public float turns(long now, float partial) {
        return -(indicatedJ() + remaining(now,partial)) / Electrical.CELL_BATCH_J;
    }

    public boolean live(long now) {
        return sampled >= 0 && sampled <= now && now-sampled < PowerWindow.TICKS;
    }
}
