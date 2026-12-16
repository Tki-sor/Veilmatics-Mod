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

/// The same EnergyBuffer as installed mines. Only paid strokes and signed
/// receipts travel to nearby observers; neither the seam nor its reserve does.
public final class MineHead extends EnergyBuffer {
    private static final int COST = MineCycle.ENERGY_J;
    private static final int WINDOW = PowerWindow.TICKS;
    private long sample = -1;
    private int before;
    private int receipt;

    MineHead(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    static void settle(ServerLevel level, BlockPos pos, int previous, int delivered) {
        if (!(TransportBlockEntity.present(level, pos) instanceof MineHead head) || head.isRemoved()) return;
        if (delivered == 0 && previous == head.joules()) return;
        head.sample = level.getGameTime();
        head.before = Math.clamp(previous, 0, COST);
        head.receipt = delivered;
        var state = head.getBlockState();
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    private boolean current(long now) {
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
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var out = new CompoundTag();
        out.putInt("joules", joules());
        if (level != null && current(level.getGameTime())) {
            out.putLong("skip_sample", sample);
            out.putInt("skip_from", before);
            if (receipt != 0) out.putInt("skip_receipt", receipt);
        }
        return out;
    }
}
