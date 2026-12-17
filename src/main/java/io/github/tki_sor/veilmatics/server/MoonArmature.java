package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import org.jspecify.annotations.Nullable;

/// The armature has no clock. Its target angle is the negative of the
/// remaining energy: accepting a fresh 20 kJ cell adds exactly one turn.
/// A display never invokes draw(), filters input or inspects either tray.
public final class MoonArmature extends EnergyBuffer {
    private static final int HOLD = PowerWindow.TICKS * 6;
    private long refused = -1;
    private long sampled = Long.MIN_VALUE;
    private int strokeJ, indicatedJ = -1;
    private float tail;
    private @Nullable Direction redirected;

    Direction socket() {
        return redirected != null ? redirected : getBlockState().getValue(MoonCellGeneratorBlock.FACING);
    }

    MoonArmature(BlockPos pos, BlockState state) { super(pos,state); }

    /// Only a real withdrawal can test the return path. A rejected exchange
    /// latches the lip for a few seconds without polling a chest or sending
    /// every retry. A missing load cannot leave a permanent fault behind.
    void hold(ServerLevel level, @Nullable Direction side) {
        long now = level.getGameTime();
        if (side == null) {
            if (!clearStop()) return;
        } else {
            if (live(now) || joules() > 0) return;
            var face = CellEnvelope.port(getBlockState().getValue(MoonCellGeneratorBlock.FACING), side);
            if (refusal(now) == face && now - (refused >> 3) < HOLD) return;
            refused = now << 3 | face.ordinal();
        }
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    boolean clearStop() {
        if (refused < 0) return false;
        refused = -1;
        return true;
    }

    public @Nullable Port refusal(long now) {
        if (refused < 0) return null;
        long age = now - (refused >> 3);
        return age >= 0 && age < HOLD + 2 * PowerWindow.TICKS ? Port.product((int) refused) : null;
    }

    /// Several branches can withdraw on the same tick. One block update
    /// carries their combined stroke, including the sub-4 kJ remainder.
    void deliver(ServerLevel server, long now, int delivered) {
        refused = -1;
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
        /// A stock machine costs no extra bytes. Reuse the existing rotor packet
        /// for a moved output; the authoritative stencil remains in saved data.
        if (level instanceof ServerLevel server) {
            var front = getBlockState().getValue(MoonCellGeneratorBlock.FACING);
            var out = MachinePorts.resolved(server, worldPosition, MachinePorts.Role.POWER_OUT, front);
            if (out != front) tag.putByte("out", (byte) out.get3DDataValue());
        }
        if (level != null && strokeJ > 0 && level.getGameTime() >= sampled
                && level.getGameTime() - sampled < PowerWindow.TICKS) {
            tag.putLong("turn", (sampled << 12) | strokeJ);
        }
        if (level != null && refusal(level.getGameTime()) != null) tag.putLong("return_stop", refused);
        return tag;
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int fresh = input.getIntOr("coil", -1);
        int code = input.getIntOr("out", -1);
        redirected = fresh >= 0 && code >= 0 && code < 6 ? Direction.from3DDataValue(code) : null;
        refused = fresh < 0 ? -1 : input.getLongOr("return_stop", -1L);
        long mark = fresh < 0 ? -1 : input.getLongOr("turn", -1L);
        long time = mark >> 12;
        if (mark >= 0 && time != sampled) {
            tail = remaining(time, 0) + Math.min(PowerWindow.LINE_J, mark & 4095);
            sampled = time;
        } else if (mark < 0) {
            sampled = -1;
            strokeJ = 0;
            tail = 0;
        }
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
