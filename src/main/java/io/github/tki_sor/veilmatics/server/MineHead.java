package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.MineCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

/// The winding brake, paid strokes and signed receipts are visible to
/// nearby observers. Neither the seam nor its reserve travels with them.
public final class MineHead extends EnergyBuffer {
    public enum Brake { RELEASED, OFF, FRONT, TOP }
    private static final Brake[] BRAKES = Brake.values();
    private static final int COST = MineCycle.ENERGY_J;
    private static final int WINDOW = PowerWindow.TICKS;
    private long sample = -1;
    private int before;
    private int receipt;
    private Brake brake = Brake.RELEASED;

    MineHead(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    static void settle(ServerLevel level, BlockPos pos, int previous, int delivered) {
        if (!(TransportBlockEntity.present(level, pos) instanceof MineHead head) || head.isRemoved()) return;
        if (delivered == 0 && previous == head.joules()) {
            head.stop(level, previous < COST ? Brake.OFF : Brake.RELEASED);
            return;
        }
        head.brake = Brake.RELEASED;
        head.sample = level.getGameTime();
        head.before = Math.clamp(previous, 0, COST);
        head.receipt = delivered;
        var state = head.getBlockState();
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    static void hold(ServerLevel level, BlockPos pos, Brake brake) {
        if (TransportBlockEntity.present(level, pos) instanceof MineHead head && !head.isRemoved())
            head.stop(level, brake);
    }

    private void stop(ServerLevel level, Brake next) {
        if (brake == next && !current(level.getGameTime())) return;
        brake = next;
        sample = -1;
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    public Brake brake() { return brake; }

    public boolean current(long now) {
        return sample >= 0 && now >= sample && now - sample < WINDOW;
    }

    /// Last stroke crosses the 4 kJ seam without turning the winding gear backwards.
    public float phase(long now, float partial) {
        float present = Math.clamp(joules(), 0, COST);
        if (!current(now)) return present / COST;
        float step = Math.clamp((now - sample + partial) / WINDOW, 0f, 1f);
        return (before + ((receipt == 0 ? present : COST) - before) * step) / COST;
    }

    public float release(long now, float partial) {
        if (receipt == 0 || !current(now)) return 0;
        return Math.clamp((now - sample + partial) / WINDOW, 0f, 1f);
    }

    /// 1..3: iron, −1..−3: copper. This is never an inventory or a predicted grade.
    public int units(long now) {
        return current(now) ? receipt : 0;
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        sample = in.getLongOr("skip_sample", -1L);
        before = Math.clamp(in.getIntOr("skip_from", 0), 0, COST);
        receipt = Math.clamp(in.getIntOr("skip_receipt", 0), -MineCycle.MAX_GRADE, MineCycle.MAX_GRADE);
        int index = in.getByteOr("skip_brake", (byte) 0);
        brake = index > 0 && index < BRAKES.length ? BRAKES[index] : Brake.RELEASED;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var out = new CompoundTag();
        out.putInt("joules", joules());
        if (brake != Brake.RELEASED) out.putByte("skip_brake", (byte) brake.ordinal());
        if (level != null && current(level.getGameTime())) {
            out.putLong("skip_sample", sample);
            out.putInt("skip_from", before);
            if (receipt != 0) out.putInt("skip_receipt", receipt);
        }
        return out;
    }
}
