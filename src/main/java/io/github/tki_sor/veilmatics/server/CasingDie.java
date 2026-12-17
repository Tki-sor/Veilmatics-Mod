package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// The setting is only a pair of shapes. Neither the pattern nor a partly
/// closed stroke is an item slot. The same index drive as the cold mill
/// accounts for a real part and the normal or upgraded belt's escapement.
public final class CasingDie extends EnergyBuffer {
    static final int STROKE = 1;
    private Item source = Items.AIR, result = Items.AIR;
    private long started = Long.MIN_VALUE;
    private int duration;
    private float from, to;

    public CasingDie(BlockPos pos, BlockState state) {
        super(ContentRegistry.CASING_DIE.get(), pos, state);
    }

    public Item source() { return source; }
    public Item result() { return result; }

    void select(Item sample) {
        var other = PowerProbeItem.alternateCasing(sample.getDefaultInstance());
        source = other == null ? Items.AIR : sample;
        result = other == null ? Items.AIR : other;
        output = null;
        started = Long.MIN_VALUE;
    }

    void publish(ServerLevel level) {
        setChanged();
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    boolean index(ServerLevel level, BlockState bed, BlockState head) {
        if (isRemoved() || getBlockState() != head || !CasingPressBlock.fits(head, bed)
                || !level.isAreaLoaded(worldPosition, 1) || level.hasNeighborSignal(worldPosition)
                || Manufacturing.missing(level, result) != null) return false;
        int paid = Math.clamp(joules(), 0, RollPass.WORK_J);
        int request = RollPass.request(paid);
        if (request > 0) {
            boolean fast = bed.getValue(TransportBlock.UPGRADED);
            int received = PowerCableBlock.transfer(level, worldPosition, null, request, RollPass.windowJ(fast), true);
            if (received <= 0 || isRemoved()) return false;
            paid += received;
            store(paid);
            int stroke = Math.ceilDiv(paid * 127, RollPass.WORK_J);
            level.blockEvent(worldPosition, head.getBlock(), STROKE, stroke | (fast ? 128 : 0));
        }
        return paid == RollPass.WORK_J && getBlockState() == head;
    }

    void worked(ServerLevel level) {
        store(0);
        WorkshopMeter.observe(this, level.getGameTime(), result, 1, true);
    }

    /// Only a paid stroke may move. Read the angle of a stalled die from
    /// the paid half-cycle, never play a free-running loop at an idle press.
    void stroke(long now, int data) {
        from = phase(now, 0);
        to = (data & 127) / 127F;
        if (from >= to) from = 0;
        duration = RollPass.ticks((data & 128) != 0) / 2;
        started = now;
    }

    public float phase(long now, float partial) {
        if (started == Long.MIN_VALUE || now < started) return 0;
        if (now - started >= duration) return to < 1 && now - started < duration * 2 ? to : 0;
        return from + (to - from) * ((now - started + partial) / duration);
    }

    public boolean held(long now) {
        var world = getLevel();
        if (world == null || !(world.getBlockEntity(worldPosition.below()) instanceof TransportBlockEntity bed)
                || !bed.waitingForOutput(now - bed.travelTicks()) || bed.plainCargo() == source) return false;
        var end = worldPosition.relative(getBlockState().getValue(CasingPressBlock.FACING));
        return world.getChunkSource().hasChunk(end.getX() >> 4, end.getZ() >> 4);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (source != Items.AIR) out.store("blank", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(source));
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        select(in.read("blank", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR));
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
