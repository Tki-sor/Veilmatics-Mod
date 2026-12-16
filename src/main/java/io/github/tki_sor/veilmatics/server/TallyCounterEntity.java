package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.BatchCounter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Only the dial, public filter and gearing live here. A tally never owns a cargo or a sample.
public final class TallyCounterEntity extends BlockEntity {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private final BatchCounter register = new BatchCounter();
    @Nullable private Identifier sample;
    private long lastClick = -1;
    private boolean dirty;

    public TallyCounterEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.TALLY_MOVEMENT.get(), pos, state);
    }

    public long total() { return register.total(); }
    public int lot() { return register.lot(); }
    public int position() { return register.tooth(); }
    public long lastClick() { return lastClick; }
    public @Nullable Identifier sample() { return sample; }
    int signal() { return register.signal(); }
    boolean powered(long now) { return register.conducting(now); }

    /// A belt with no meters discovers that on its first successful transfer, not on each transfer.
    /// A newly added or returning meter invalidates only the one belt it points at.
    static byte delivered(ServerLevel level, BlockPos source, int mask, Item item) {
        int attached = 0;
        for (int i = 0; i < SIDES.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            var side = SIDES[i];
            if (TransportBlockEntity.present(level, source.relative(side)) instanceof TallyCounterEntity meter
                    && meter.getBlockState().getValue(TallyCounterBlock.FACING) == side.getOpposite()) {
                attached |= 1 << i;
                meter.accept(level, item);
            }
        }
        return (byte) attached;
    }

    static void reconnect(ServerLevel level, BlockPos pos, BlockState state) {
        var observed = pos.relative(state.getValue(TallyCounterBlock.FACING));
        if (TransportBlockEntity.present(level, observed) instanceof TransportBlockEntity segment)
            segment.noticeCounter();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof TallyCounterBlock block) {
            reconnect(server, worldPosition, getBlockState());
            if (getBlockState().getValue(TallyCounterBlock.POWERED) || powered(server.getGameTime()))
                server.scheduleTick(worldPosition, block, 1);
        }
    }

    private void accept(ServerLevel server, Item item) {
        if (sample != null && !sample.equals(BuiltInRegistries.ITEM.getKey(item))) return;
        lastClick = server.getGameTime();
        register.advance(lastClick);
        changed(server);
    }

    void adjust(ServerLevel server, ItemStack held, boolean reset) {
        if (reset) register.zero();
        else if (held.isEmpty()) register.shift();
        else {
            Identifier type = BuiltInRegistries.ITEM.getKey(held.getItem());
            int size = Math.min(BatchCounter.MAX_LOT, held.getCount());
            sample = type.equals(sample) && register.lot() == size ? null : type;
            register.preset(size);
        }
        lastClick = -1;
        changed(server);
    }

    boolean consumeChange() {
        boolean notify = dirty;
        dirty = false;
        return notify;
    }

    private void changed(ServerLevel server) {
        dirty = true;
        server.blockEntityChanged(worldPosition);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("total", register.total());
        output.putInt("lot", register.lot());
        output.putInt("tooth", register.tooth());
        if (sample != null) output.store("sample", Identifier.CODEC, sample);
        if (register.pulseUntil() != 0) output.putLong("release", register.pulseUntil());
        if (lastClick >= 0) output.putLong("strike", lastClick);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        register.restore(input.getLongOr("total", 0), input.getIntOr("lot", 8),
                input.getIntOr("tooth", 0), input.getLongOr("release", 0));
        sample = input.read("sample", Identifier.CODEC).orElse(null);
        lastClick = input.getLongOr("strike", -1);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
