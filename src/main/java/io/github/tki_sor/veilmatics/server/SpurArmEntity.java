package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.SpurRatchet;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Five ratchet profiles. Store only the progress on the selected tooth, never
/// an item or a second inventory. No ticker; the bed calls this on a hand-off.
public final class SpurArmEntity extends BlockEntity {
    static final int MAIN_STOP = 1, SIDE_STOP = 2;
    private int teeth;
    private int refused, stops;
    private int duration = 5;
    private boolean intoPocket;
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
        teeth = refused = stops = 0;
        setChanged();
        if (level instanceof ServerLevel server) server.blockEvent(worldPosition,
                getBlockState().getBlock(), SpurArmBlock.STROKE, 16);
    }

    void delivered(ServerLevel level, boolean side) {
        refused = stops = 0;
        int next = SpurArmBlock.sampling(getBlockState()) ? 0 : SpurRatchet.after(cam(), teeth, side);
        if (teeth != next) {
            teeth = next;
            level.blockEntityChanged(worldPosition);
        }
        level.blockEvent(worldPosition, getBlockState().getBlock(), SpurArmBlock.STROKE, teeth | (side ? 8 : 0));
    }

    /// A single missed turn can be normal traffic. Latch only a repeated
    /// refusal and clear it on the existing delivery pulse. No polling.
    void denied(ServerLevel level, int mask) {
        int held = mask == refused ? mask : 0;
        refused = mask;
        if (held == stops || isRemoved()) return;
        stops = held;
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    void stroke(long tick, int data) {
        stops = 0;
        strokeAt = data == 16 ? Long.MIN_VALUE : tick;
        teeth = Math.min(SpurRatchet.limit(cam()), data & 7);
        extended = (data & 8) != 0;
        duration = 5;
        intoPocket = false;
        if (level == null) return;
        var bedPos = worldPosition.below();
        if (!extended) {
            duration = Math.min(5, TransportBlock.interval(level.getBlockState(bedPos)));
            return;
        }
        var at = bedPos.relative(getBlockState().getValue(SpurArmBlock.FACING));
        var chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
        if (chunk == null) return;
        var bed = chunk.getBlockState(at);
        if (!BeltCrown.goodBed(bed)) return;
        duration = TransportBlock.interval(bed);
        intoPocket = BeltCrown.centered(level, at, bed);
    }

    /// A hand or picker can lift the stalled parcel. Do not light the new
    /// one while it is moving or before its first unsuccessful retry.
    public @Nullable Direction heldLine(long now) {
        if (stops == 0 || level == null
                || !(level.getBlockEntity(worldPosition.below()) instanceof TransportBlockEntity bed)
                || !SpurArmBlock.fits(getBlockState(), bed.getBlockState())
                || !bed.waitingForOutput(now - bed.travelTicks())) return null;
        return TransportBlock.output(bed.getBlockState());
    }

    public boolean mainStopped() { return (stops & MAIN_STOP) != 0; }
    public boolean sideStopped() { return (stops & SIDE_STOP) != 0; }
    public int duration() { return duration; }
    public boolean intoPocket() { return intoPocket; }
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
        stops = input.getByteOr("stops", (byte) 0) & (MAIN_STOP | SIDE_STOP);
        strokeAt = Long.MIN_VALUE;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = saveCustomOnly(registries);
        if (stops != 0) tag.putByte("stops", (byte) stops);
        return tag;
    }
}
