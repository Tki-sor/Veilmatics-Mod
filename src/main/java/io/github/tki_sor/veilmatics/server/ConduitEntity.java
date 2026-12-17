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
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ConduitEntity extends BlockEntity implements ConduitHost {
    private final LoomContents contents = new LoomContents(this);

    private VoxelShape fittings = Shapes.empty(), frame = Shapes.empty(), union = Shapes.empty();

    VoxelShape around(VoxelShape column) {
        var bore = contents.shape();
        if (column != frame || bore != fittings) {
            frame = column;
            fittings = bore;
            union = Shapes.or(column,bore);
        }
        return union;
    }

    public ConduitEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.CONDUIT_ENTITY.get(), pos, state);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (contents.hasSignal() && level instanceof ServerLevel server) SignalLanes.around(server,worldPosition);
    }
    @Override public void setRemoved() {
        super.setRemoved();
        if (contents.hasSignal() && level instanceof ServerLevel server) SignalLanes.around(server,worldPosition);
    }
    @Override public LoomContents conduits() { return contents; }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) contents.drop(server);
        super.preRemoveSideEffects(pos, state);
    }
    @Override public boolean triggerEvent(int type, int data) { return contents.event(type, data); }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        contents.save(out);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        contents.load(in);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = saveCustomOnly(registries);
        contents.stamp(tag);
        return tag;
    }
}
