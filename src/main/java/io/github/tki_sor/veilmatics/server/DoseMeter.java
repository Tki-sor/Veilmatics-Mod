package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.DoseRegister;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import java.util.WeakHashMap;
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

/// A removable register on the outside of one tube. The tube still has no ticker,
/// entity or fluid inventory. The index contains only primitive positions; no level
/// or chunk is kept alive by a meter in an unloaded part of the factory.
public final class DoseMeter extends BlockEntity {
    private static final WeakHashMap<ServerLevel, Long2ByteOpenHashMap> SITES = new WeakHashMap<>();
    private static final int HOLD_TICKS = 2;
    private final DoseRegister dial = new DoseRegister();
    private @Nullable Direction mounted;
    private int lastReading;
    private long earliestBeat;
    private boolean dirty;

    public DoseMeter(BlockPos pos, BlockState state) {
        super(ContentRegistry.DOSE_REGISTER.get(), pos, state);
    }

    private void watch(@Nullable Direction next) {
        if (!(level instanceof ServerLevel server) || mounted == next) return;
        if (mounted != null) {
            var map = SITES.get(server);
            if (map != null) {
                long prior = worldPosition.relative(mounted).asLong();
                int rest = map.get(prior) & ~(1 << mounted.getOpposite().ordinal());
                if (rest == 0) map.remove(prior);
                else map.put(prior, (byte)rest);
                if (map.isEmpty()) SITES.remove(server);
            }
        }
        mounted = next;
        if (next == null) return;
        var map = SITES.computeIfAbsent(server, k -> new Long2ByteOpenHashMap());
        var key = worldPosition.relative(next).asLong();
        map.put(key, (byte)(map.get(key) | 1 << next.getOpposite().ordinal()));
    }

    @Override public void onLoad() {
        super.onLoad();
        var state = getBlockState();
        watch(state.getValue(DoseMeterBlock.FACING));
        lastReading = dial.comparator();
        if (level instanceof ServerLevel server && (dial.pending() > 0 || state.getValue(DoseMeterBlock.POWERED)))
            server.scheduleTick(worldPosition, state.getBlock(), HOLD_TICKS);
    }

    @Override public void setBlockState(BlockState state) {
        super.setBlockState(state);
        if (!isRemoved() && state.getBlock() instanceof DoseMeterBlock) watch(state.getValue(DoseMeterBlock.FACING));
    }

    @Override public void setRemoved() {
        watch(null);
        super.setRemoved();
    }

    @Override public void onChunkUnloaded() {
        watch(null);
        super.onChunkUnloaded();
    }

    /// Called once before splitting a committed stroke into visual outlet bands.
    /// No adjacent block search, no polling, and no traffic for simulated transfers.
    static void record(ServerLevel level, BlockPos pipe, boolean molten, int amount) {
        if (SITES.isEmpty() || amount <= 0) return;
        var map = SITES.get(level);
        if (map == null) return;
        for (int mask = map.get(pipe.asLong()); mask != 0; mask &= mask - 1) {
            var side = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(mask)];
            var pos = pipe.relative(side);
            if (PowerCableBlock.loaded(level, pos) == null || !(level.getBlockEntity(pos) instanceof DoseMeter meter)
                    || meter.isRemoved() || meter.mounted != side.getOpposite()) continue;
            meter.dial.deliver(molten, amount);
            meter.wake(level);
        }
    }

    private void wake(ServerLevel level) {
        if (!dirty) level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        dirty = true;
        level.blockEntityChanged(worldPosition);
    }

    /// Delay neighbour updates until after every chamber in the root transfer is settled.
    /// Even when one bucket fills four quarters at once the output still has four edges.
    void tick(ServerLevel level, BlockState state) {
        long now = level.getGameTime();
        boolean high = state.getValue(DoseMeterBlock.POWERED);
        if (now >= earliestBeat && (high || dial.pending() != 0)) {
            high = !high && dial.takeBeat();
            earliestBeat = now + HOLD_TICKS;
            state = state.setValue(DoseMeterBlock.POWERED, high);
            level.setBlockAndUpdate(worldPosition, state);
            level.blockEntityChanged(worldPosition);
        }
        if (high || dial.pending() != 0)
            level.scheduleTick(worldPosition, state.getBlock(), Math.clamp(earliestBeat - now, 1, HOLD_TICKS));
        if (dirty) {
            dirty = false;
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            if (lastReading != dial.comparator() && ComparatorOutput.canNotify(level, worldPosition)) {
                lastReading = dial.comparator();
                ComparatorOutput.update(level, worldPosition, state.getBlock());
            }
        }
    }

    void turn(ServerLevel level, boolean rewind) {
        if (rewind) dial.rewind();
        else dial.select(dial.scale().next());
        wake(level);
    }

    public long total(boolean hot) { return dial.volume(hot); }
    public int signal() { return dial.comparator(); }
    public long pending() { return dial.pending(); }
    public int stepMb() { return dial.scale().millibuckets; }

    private static String format(long amount) {
        return amount <= Integer.MAX_VALUE ? EngineeringUnits.volume((int)amount)
                : amount / 1_000 + "." + String.format(java.util.Locale.ROOT, "%03d", amount % 1_000) + " B";
    }

    Component reading(boolean attached) {
        if (!attached) return Component.translatable("status.veilmatics.dose_meter.absent");
        var line = Component.translatable(dial.molten() ? "status.veilmatics.dose_meter.lava"
                : "status.veilmatics.dose_meter.water", format(dial.volume(dial.molten())),
                format(dial.remainder()), format(stepMb()));
        if (dial.pending() > 0) line.append(Component.translatable("status.veilmatics.dose_meter.queue", dial.pending()));
        return line;
    }

    // Render-only hand position. A reconnect starts on the stored mark, not a phantom delivery.
    private int signal = -1;
    private long movedAt;
    private float from, travel;
    private static final int DIAL = 4096;

    public float fraction(float partial) {
        if (signal < 0 || level == null) return 0;
        float t = Math.clamp((level.getGameTime() - movedAt + partial) / 7f, 0f, 1f);
        return t == 1f ? (signal & (DIAL - 1)) / (float)DIAL : from + travel * t * (2 - t);
    }

    public int scaleIndex() { return (signal >> 12) & 3; }
    public boolean hot() { return signal >= 0 && (signal & 0x4000) != 0; }
    public boolean wet() { return signal >= 0 && (signal & 0x8000) != 0; }

    private int display() {
        int amount = dial.remainder() * DIAL / stepMb();
        int setting = dial.scale().ordinal() << 12;
        long volume = dial.volume(dial.molten());
        // A count of complete turns disambiguates e.g. four successive 1 B fills at the zero mark.
        int turns = (int)((volume - dial.remainder()) / stepMb() & 0x7fff) << 16;
        return amount | setting | (dial.molten() ? 0x4000 : 0) | (volume != 0 ? 0x8000 : 0) | turns;
    }

    private void follow(int next) {
        if (next == signal) return;
        float target = (next & (DIAL - 1)) / (float)DIAL;
        boolean sameScale = signal != -1 && ((next ^ signal) & 0x7000) == 0 && (next & 0x8000) != 0;
        from = sameScale ? fraction(0) % 1f : target;
        int cycles = ((next >>> 16) - (signal >>> 16)) & 0x7fff;
        travel = sameScale ? target - from + Math.min(cycles, 1) : 0;
        if (travel < 0) travel += 1;
        signal = next;
        movedAt = level == null ? 0 : level.getGameTime();
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        var face = input.getInt("dial_face");
        if (face.isPresent()) {
            follow(face.get());
            return;
        }
        dial.restore(DoseRegister.Scale.of(input.getIntOr("step_mb", 1_000)),
                input.getLongOr("water_mb", 0), input.getLongOr("lava_mb", 0),
                input.getIntOr("water_step", 0), input.getIntOr("lava_step", 0),
                input.getLongOr("pending", 0), input.getBooleanOr("hot", false));
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("step_mb", stepMb());
        output.putLong("water_mb", dial.volume(false));
        output.putLong("lava_mb", dial.volume(true));
        output.putInt("water_step", dial.part(false));
        output.putInt("lava_step", dial.part(true));
        output.putLong("pending", dial.pending());
        output.putBoolean("hot", dial.molten());
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("dial_face", display());
        return tag;
    }
}
