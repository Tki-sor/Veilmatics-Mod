package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.SpurRatchet;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Five ratchet profiles. Store only the progress on the selected tooth, never
/// an item or a second inventory. No ticker; the bed calls this on a hand-off.
public final class SpurArmEntity extends BlockEntity {
    private int teeth;
    private long strokeAt = Long.MIN_VALUE;
    private boolean extended;

    public SpurArmEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.SPUR_ARM_ENTITY.get(), pos, state);
    }

    private int cam() {
        return getBlockState().getValue(SpurArmBlock.CAM);
    }

    public boolean branchDue() {
        return SpurRatchet.sideDue(cam(), teeth);
    }

    boolean permitsOverflow() {
        return SpurRatchet.permitsOverflow(cam());
    }

    void resetCam() {
        teeth = 0;
        setChanged();
        if (level instanceof ServerLevel server) server.blockEvent(worldPosition,
                getBlockState().getBlock(), SpurArmBlock.STROKE, 16);
    }

    /// If a branch is full, hold that tooth. It gets the first opportunity
    /// when it clears, but never a stack of retrospective deliveries.
    void delivered(ServerLevel level, boolean side) {
        int next = SpurRatchet.after(cam(), teeth, side);
        if (teeth != next) {
            teeth = next;
            level.blockEntityChanged(worldPosition);
        }
        level.blockEvent(worldPosition, getBlockState().getBlock(), SpurArmBlock.STROKE, teeth | (side ? 8 : 0));
    }

    void stroke(long tick, int data) {
        strokeAt = data == 16 ? Long.MIN_VALUE : tick;
        teeth = Math.min(SpurRatchet.limit(cam()), data & 7);
        extended = (data & 8) != 0;
    }

    public int teeth() { return teeth; }
    public boolean extended() { return extended; }
    public long strokeAt() { return strokeAt; }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("tooth", teeth);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        teeth = Math.clamp(input.getIntOr("tooth", 0), 0, SpurRatchet.limit(cam()));
        strokeAt = Long.MIN_VALUE;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
