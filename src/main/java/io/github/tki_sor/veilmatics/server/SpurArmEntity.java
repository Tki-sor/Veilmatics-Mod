package io.github.tki_sor.veilmatics.server;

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

/// Four ratchet profiles. Store only the progress on the selected tooth, never
/// an item or a second inventory. No ticker; the bed calls this on a hand-off.
public final class SpurArmEntity extends BlockEntity {
    private int teeth;
    private long strokeAt = Long.MIN_VALUE;
    private boolean extended;

    public SpurArmEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.SPUR_ARM_ENTITY.get(), pos, state);
    }

    private int quota() {
        int cam = getBlockState().getValue(SpurArmBlock.CAM);
        return cam == 3 ? 0 : 1 << cam;
    }

    public boolean branchDue() {
        int count = quota();
        return count > 0 && teeth >= count;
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
        int next = side ? 0 : Math.min(quota(), teeth + 1);
        if (teeth != next) {
            teeth = next;
            level.blockEntityChanged(worldPosition);
        }
        level.blockEvent(worldPosition, getBlockState().getBlock(), SpurArmBlock.STROKE, teeth | (side ? 8 : 0));
    }

    void stroke(long tick, int data) {
        strokeAt = data == 16 ? Long.MIN_VALUE : tick;
        teeth = Math.min(quota(), data & 7);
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
        teeth = Math.clamp(input.getIntOr("tooth", 0), 0, quota());
        strokeAt = Long.MIN_VALUE;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
