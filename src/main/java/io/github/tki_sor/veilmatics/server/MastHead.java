package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.SpanLoss;
import io.github.tki_sor.veilmatics.simulation.TransferContacts;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// The line owns no energy reserve. Keep its conversion residue so many
/// small deliveries cannot round their way around the distance penalty.
public final class MastHead extends BlockEntity {
    private int debt;
    private int windingDebt;
    private boolean drawing;
    private long measuredAt = Long.MIN_VALUE;
    private int measuredLength;
    private @Nullable TransferContacts meter;

    public MastHead(BlockPos pos, BlockState state) {
        super(ContentRegistry.MAST_HEAD.get(), pos, state);
    }

    /// Rendering may ask several times in one frame. Don't probe unloaded
    /// neighbours at all and don't schedule any work on an idle server.
    public int visibleSpan() {
        var level = getLevel();
        if (level == null || !level.isClientSide()) return 0;
        long now = level.getGameTime();
        if (measuredAt != now) {
            var run = SpanMastBlock.survey(level, getBlockPos(), getBlockState(), false);
            measuredLength = run.linked() ? run.length() : 0;
            measuredAt = now;
        }
        return measuredLength;
    }

    boolean enter() {
        if (drawing) return false;
        drawing = true;
        return true;
    }

    void leave() { drawing = false; }

    int debt(boolean boosted) { return boosted ? windingDebt : debt; }

    void owe(boolean boosted, int next) {
        if (next == debt(boosted)) return;
        if (boosted) windingDebt = next;
        else debt = next;
        setChanged();
    }

    void paid(ServerLevel level, int joules) {
        if (meter == null) meter = new TransferContacts();
        meter.deliver(level.getGameTime(), false, joules);
        var mast = getBlockState().getBlock();
        if (!level.getBlockTicks().hasScheduledTick(getBlockPos(), mast))
            level.scheduleTick(getBlockPos(), mast, 1);
    }

    int watts(long now) {
        return meter == null ? 0 : TransferContacts.watts(meter.settledSample(now), false);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel level && getBlockState().getValue(SpanMastBlock.LOAD) != 0)
            level.scheduleTick(getBlockPos(), getBlockState().getBlock(), 1);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        windingDebt = Math.clamp(input.getIntOr("winding_debt", 0), 0, SpanLoss.BOOST_SCALE - 1);
        debt = Math.clamp(input.getIntOr("line_debt", 0), 0, SpanLoss.SCALE - 1);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (windingDebt != 0) output.putInt("winding_debt", windingDebt);
        if (debt != 0) output.putInt("line_debt", debt);
    }
}
