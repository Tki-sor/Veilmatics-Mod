package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import io.github.tki_sor.veilmatics.simulation.VaneWindow.Sample;
import io.github.tki_sor.veilmatics.simulation.VaneWindow.Trip;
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
public final class FlowVane extends BlockEntity {
    private static final InstrumentMounts SITES = new InstrumentMounts();
    private final VaneWindow window = new VaneWindow();
    private final InstrumentMounts.Token clip = new InstrumentMounts.Token();
    private @Nullable Direction mounted;
    private Trip trip = Trip.QUIET;
    private int port = -1, rotor, visual, strength;
    private boolean attached, waiting;
    private float offset;
    private long movedAt;

    public FlowVane(BlockPos pos, BlockState state) {
        super(ContentRegistry.VANE_SPINDLE.get(), pos, state);
    }

    private void watch(@Nullable Direction next) {
        if (!(level instanceof ServerLevel server) || mounted == next) return;
        SITES.remount(server, worldPosition, clip, mounted, next);
        mounted = next;
        window.clear();
        waiting = attached = false;
    }

    /// A bucket can be poured immediately after installation, before onLoad.
    @Override public void clearRemoved() {
        super.clearRemoved();
        if (level instanceof ServerLevel server && server.getServer().isSameThread())
            watch(getBlockState().getValue(FlowVaneBlock.FACING));
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemoved()) return;
        var state = getBlockState();
        watch(state.getValue(FlowVaneBlock.FACING));
        if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, state.getBlock(), 1);
    }

    @Override public void setBlockState(BlockState state) {
        super.setBlockState(state);
        if (!isRemoved() && state.getBlock() instanceof FlowVaneBlock) watch(state.getValue(FlowVaneBlock.FACING));
    }

    @Override public void setRemoved() {
        watch(null);
        super.setRemoved();
    }

    @Override public void onChunkUnloaded() {
        watch(null);
        super.onChunkUnloaded();
    }

    static boolean fitted(ServerLevel level, BlockPos pipe) { return SITES.faces(level, pipe) != 0; }

    /// Both endpoints of each real edge are observed separately. A vane
    /// selects precisely one of them. The chosen side remains latched across
    /// a change of route, so a neighbouring delivery cannot heal its alarm.
    static void cross(ServerLevel level, BlockPos pipe, Direction face, boolean outward, boolean hot, int mb) {
        for (int mask = SITES.faces(level, pipe); mask != 0; mask &= mask - 1) {
            var side = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(mask)];
            var pos = pipe.relative(side);
            if (!(TransportBlockEntity.present(level, pos) instanceof FlowVane unit)
                    || unit.isRemoved() || unit.mounted != side.getOpposite()) continue;
            if (unit.port < 0) unit.engage(level);
            if (unit.port != face.ordinal()) continue;
            unit.window.note(level.getGameTime(), outward, hot, mb);
            if (!unit.waiting) {
                level.scheduleTick(pos, unit.getBlockState().getBlock(), 1);
                unit.waiting = true;
            }
        }
    }

    private int options(ServerLevel server) {
        return mounted == null ? 0 : FlowVaneBlock.mouths(server, worldPosition, mounted);
    }

    private void engage(ServerLevel server) {
        int mouths = options(server);
        if (port < 0 && mouths != 0) {
            port = Integer.numberOfTrailingZeros(mouths);
            server.blockEntityChanged(worldPosition);
        }
        boolean live = port >= 0 && (mouths & 1 << port) != 0;
        if (!live && attached) window.clear();
        attached = live;
    }

    int signal() { return strength; }

    Sample sample(ServerLevel server) {
        return port < 0 || (options(server) & 1 << port) == 0 ? Sample.BLANK : window.sample(server.getGameTime());
    }

    void tick(ServerLevel server, BlockState state) {
        engage(server);
        long now = server.getGameTime();
        var flow = attached ? window.sample(now) : Sample.BLANK;
        boolean high = flow.tripped(trip);
        int old = strength;
        strength = flow.strength();
        int draw = (attached ? port + 1 : 0) | flow.direction() << 3 | flow.grade() << 5
                | (flow.hot() ? 256 : 0) | (flow.primed() ? 512 : 0) | trip.ordinal() << 10;
        boolean changed = draw != visual;
        visual = draw;
        var settled = state.setValue(FlowVaneBlock.POWERED, high);
        if (state != settled) {
            server.setBlock(worldPosition, settled, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            FlowVaneBlock.notifyTerminal(server, worldPosition, settled);
        } else if (changed) server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (old != strength) ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
        // Stop polling as soon as the last receipt drops out of the
        // four-second register. A new transaction wakes this vane again.
        waiting = flow.primed() && flow.idle() < VaneWindow.LENGTH;
        if (waiting) {
            int next = flow.idle() < VaneWindow.COAST ? VaneWindow.COAST : VaneWindow.LENGTH;
            if (trip.delay > flow.idle()) next = Math.min(next, trip.delay);
            server.scheduleTick(worldPosition, state.getBlock(), Math.clamp(next - flow.idle(), 1, 4));
        }
    }

    Component turn(ServerLevel server, boolean alarm) {
        int mask = options(server);
        if (alarm) trip = trip.next();
        else if (mask != 0) {
            int later = mask & (-1 << (port + 1));
            int next = Integer.numberOfTrailingZeros(later == 0 ? mask : later);
            if (next != port) {
                window.clear();
                port = next;
            }
        }
        server.blockEntityChanged(worldPosition);
        tick(server, getBlockState());
        return alarm ? FlowVaneBlock.trip(trip) : reading(server);
    }

    private Component face() {
        return Component.translatable("factory.veilmatics.side." + FluidPipeBlock.SIDES[port].getSerializedName());
    }

    Component reading(ServerLevel server) {
        var measured = sample(server);
        if (port < 0 || measured == Sample.BLANK) return FlowVaneBlock.text("absent");
        if (!measured.primed()) return FlowVaneBlock.text("waiting", face(), FlowVaneBlock.trip(trip));
        return FlowVaneBlock.text(measured.ready() ? "receipt" : "partial", face(),
                FlowVaneBlock.text(measured.hot() ? "hot" : "water"),
                measured.incoming(), measured.outgoing(), FlowVaneBlock.trip(trip));
    }

    public int visual() { return visual; }

    /// Integrate only the local pointer. Network updates contain a small
    /// drive class and a sign, never a changing angle or any inventory.
    public float angle(long now, float partial) {
        int direction = rotor & 3;
        if (direction == 0 || direction == VaneWindow.BOTH) return offset;
        long delta = Math.max(0, now - movedAt);
        float speed = 3 + (rotor >>> 2 & 7);
        float sign = direction == VaneWindow.IN ? -1 : 1;
        return (offset + sign * ((delta % 360) + partial) * speed) % 360;
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int draw = input.getIntOr("vane", -1);
        if (draw >= 0) {
            long now = level == null ? 0 : level.getGameTime();
            offset = angle(now, 0);
            movedAt = now;
            rotor = draw >>> 3 & 31;
            visual = draw;
            return;
        }
        port = input.getIntOr("throat", -1);
        if (port < -1 || port >= 6) port = -1;
        trip = Trip.of(input.getIntOr("mode", 0));
        window.clear();
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("throat", port);
        output.putInt("mode", trip.ordinal());
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("vane", visual);
        return tag;
    }
}
