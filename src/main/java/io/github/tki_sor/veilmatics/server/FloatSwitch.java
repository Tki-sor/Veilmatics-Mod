package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// External, dry-contact level gauge. A rise or draw wakes the adjacent switch
/// after the root transaction commits. No ticker and no new reservoir on a pipe.
public final class FloatSwitch extends BlockEntity {
    private static final InstrumentMounts MOUNTS = new InstrumentMounts();
    private static final int SCALE = 256;

    private final InstrumentMounts.Token clip = new InstrumentMounts.Token();
    private @Nullable Direction mounted;
    private FloatContact dogs = FloatContact.FACTORY;
    private int latch, capacity, amount, revision;
    private boolean twin;
    private int lastScale = -1;
    private long changed;
    private float from;

    public FloatSwitch(BlockPos pos, BlockState state) {
        super(ContentRegistry.FLOAT_CONTACT.get(), pos, state);
    }

    static void wake(ServerLevel level, BlockPos watched) {
        for (int faces = MOUNTS.faces(level, watched); faces != 0; faces &= faces - 1) {
            var from = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(faces)];
            var site = watched.relative(from);
            if (TransportBlockEntity.present(level, site) instanceof FloatSwitch meter
                    && meter.mounted == from.getOpposite()) {
                level.scheduleTick(site, meter.getBlockState().getBlock(), 1);
            }
        }
    }

    private void watch(@Nullable Direction next) {
        if (!(level instanceof ServerLevel server) || mounted == next) return;
        MOUNTS.remount(server, worldPosition, clip, mounted, next);
        mounted = next;
    }

    /// A bucket can be poured immediately after installation, before onLoad.
    @Override public void clearRemoved() {
        super.clearRemoved();
        if (level instanceof ServerLevel server && server.getServer().isSameThread())
            watch(getBlockState().getValue(FloatSwitchBlock.FACING));
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemoved()) return;
        watch(getBlockState().getValue(FloatSwitchBlock.FACING));
        if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    @Override public void setBlockState(BlockState state) {
        super.setBlockState(state);
        if (!isRemoved() && state.getBlock() instanceof FloatSwitchBlock && level instanceof ServerLevel server) {
            var face = state.getValue(FloatSwitchBlock.FACING);
            if (mounted != face) {
                if (mounted != null) latch = FloatContact.INITIAL;
                watch(face);
                server.scheduleTick(worldPosition, state.getBlock(), 1);
            }
        }
    }

    @Override public void setRemoved() {
        watch(null);
        super.setRemoved();
    }

    @Override public void onChunkUnloaded() {
        watch(null);
        super.onChunkUnloaded();
    }

    public FloatContact setting() { return dogs; }
    public int amount() { return amount; }
    public int capacity() { return capacity; }
    public boolean twin() { return twin; }
    public int latched() { return latch; }
    int revision() { return revision; }
    int signal() { return amount <= 0 || capacity <= 0 ? 0 : 1 + 14 * amount / capacity; }
    boolean powered() { return capacity > 0 && dogs.live(latch); }

    /// An unavailable hot core never falls back to the water chamber. An opaque
    /// enclosure or an unloaded adjacent chunk must not look like an empty tank.
    private void measure(ServerLevel server) {
        var at = worldPosition.relative(getBlockState().getValue(FloatSwitchBlock.FACING));
        var state = PowerCableBlock.loaded(server, at);
        capacity = amount = 0;
        twin = false;
        if (state == null) return; // keep the mechanical latch for when the same neighbour reloads
        if (!server.getWorldBorder().isWithinBounds(at)) { latch=FloatContact.INITIAL; return; }
        if (state.getBlock() instanceof WaterworksBlock.Core || state.getBlock() instanceof WaterworksBlock.Glass) {
            var view=VoxelPlant.read(server,at);
            var station=view.formed()?WaterworksEntity.at(server,view):null;
            if(station==null || dogs.hot()){latch=FloatContact.INITIAL; return;}
            station.refresh(view);
            var courses=station.rack.courses();
            if(state.getBlock() instanceof WaterworksBlock.Glass){
                // One floor may have a different footprint to the storey above. Sense
                // actual water in that horizontal course, not a share of the bounding box.
                int floor=at.getY()*16, base=courses.below16(floor);
                capacity=courses.below16(floor+16)-base;
                amount=Math.clamp(station.volume()-base,0,capacity);
            } else {
                capacity=courses.capacity();
                amount=Math.min(station.volume(),capacity);
            }
            if(capacity>0)latch=dogs.latch(latch,amount,capacity);
            else latch=FloatContact.INITIAL;
            return;
        }
        if (!(state.getBlock() instanceof ProcessBuffer.Host host) || host.tankCapacity() <= 0) {
            latch = FloatContact.INITIAL;
            return;
        }
        if (!(TransportBlockEntity.present(server, at) instanceof ProcessBuffer tank)) return;
        twin = host.hasCore();
        if (dogs.hot() && !twin) {
            latch = FloatContact.INITIAL;
            return;
        }
        capacity = dogs.hot() ? ProcessWater.QUENCH_LAVA_MB : host.tankCapacity();
        amount = dogs.hot() ? tank.lavaMb() : tank.waterMb();
        latch = dogs.latch(latch, amount, capacity);
    }

    /// Called only for a new installation. A missing source keeps the design
    /// (including a lava contact) but cannot import a high latch from the old site.
    void fitStops(ServerLevel server, FloatContact setting) {
        dogs = setting;
        latch = FloatContact.INITIAL;
        server.blockEntityChanged(worldPosition);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    boolean set(ServerLevel server, FloatContact next) {
        if (isRemoved() || level != server || dogs.equals(next) || next.hot() && !twin) return false;
        if (next.hot() != dogs.hot()) latch = FloatContact.INITIAL;
        dogs = next;
        revision = (revision + 1) & 0x7fff;
        refresh(server, true);
        return true;
    }

    void refresh(ServerLevel server, boolean edit) {
        int before = latch, prior = signal(), oldFace = face();
        measure(server);
        var state = getBlockState();
        boolean on = powered();
        if (edit || latch != before) server.blockEntityChanged(worldPosition);
        if (state.getValue(FloatSwitchBlock.POWERED) != on) {
            server.setBlockAndUpdate(worldPosition, state.setValue(FloatSwitchBlock.POWERED, on));
        } else if (edit || oldFace != face()) {
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        if (prior != signal()) ComparatorOutput.update(server, worldPosition, state.getBlock());
    }

    Component reading() {
        if (capacity <= 0) return Component.translatable("float_switch.veilmatics.missing");
        return Component.translatable(dogs.hot() ? "float_switch.veilmatics.core" : "float_switch.veilmatics.tank",
                EngineeringUnits.volume(amount), EngineeringUnits.volume(capacity),
                EngineeringUnits.volume(dogs.lowMb(capacity)), EngineeringUnits.volume(dogs.highMb(capacity)),
                Component.translatable(powered() ? "float_switch.veilmatics.on" : "float_switch.veilmatics.off"));
    }

    /// A 256-division face is enough to draw the rod. Only the open menu gets
    /// precise values. Neither this display nor the menu drives the actual switch.
    private int face() {
        int position = capacity == 0 ? 0 : amount == 0 ? 1 : 1 + Math.max(1, amount * SCALE / capacity);
        return position << 10 | dogs.code();
    }

    public boolean visible() { return lastScale > 0; }
    public float fraction(float partial) {
        if (!visible() || level == null) return 0;
        float to = (lastScale - 1) / (float)SCALE;
        float t = Math.clamp((level.getGameTime() - changed + partial) / 5f, 0f, 1f);
        return from + (to - from) * t * (2 - t);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        var face = input.getInt("scale");
        if (face.isPresent()) {
            int packed = face.get();
            var next = FloatContact.decode(packed & 1023);
            int scale = Math.clamp(packed >>> 10, 0, SCALE + 1);
            if (lastScale != scale || dogs.hot() != next.hot()) {
                from = visible() && dogs.hot() == next.hot() ? fraction(0) : Math.max(0, scale - 1) / (float)SCALE;
                changed = level == null ? 0 : level.getGameTime();
            }
            dogs = next;
            lastScale = scale;
            return;
        }
        dogs = FloatContact.decode(input.getIntOr("stops", FloatContact.FACTORY.code()));
        int saved = input.getIntOr("latch", 0);
        latch = saved == FloatContact.HIGH || saved == FloatContact.LOW ? saved : FloatContact.INITIAL;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("stops", dogs.code());
        output.putInt("latch", latch);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("scale", face());
        return tag;
    }
}
