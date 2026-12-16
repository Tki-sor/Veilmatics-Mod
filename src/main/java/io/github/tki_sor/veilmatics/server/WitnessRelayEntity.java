package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Witness;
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

/// Capture pins immediately, settle the complete previous game tick only
/// once, drive the neighbours only in a scheduled tick. In particular, the
/// outcome of two simultaneous pulses cannot depend on notification order.
public final class WitnessRelayEntity extends BlockEntity {
    private Witness cycle = Witness.DEFAULT;
    private long sampleAt = Long.MIN_VALUE, stamp = Long.MIN_VALUE;
    private int pins, edges, shown = -1, shownPins = -1, levelOut = -1;
    private boolean known, staged, mounted;
    private Direction orientation;
    private long movedAt = Long.MIN_VALUE;
    private int priorArms;

    public WitnessRelayEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.WITNESS_COIL.get(), pos, state);
    }

    public Witness cycle() { return cycle; }
    public int pins() { return pins; }
    public boolean connected() { return known; }
    int strength() { return Math.max(0, levelOut); }

    public float remaining(long now, float partial) {
        if (cycle.left() == 0) return 0;
        long elapsed = stamp == Long.MIN_VALUE ? 0 : Math.max(0, now - stamp);
        return Math.clamp((cycle.left() - elapsed - partial) / cycle.window(), 0F, 1F);
    }

    private int arms() { return known ? (pins & 3) | cycle.first() : 0; }

    public float arm(int mask, long now, float partial) {
        float end = (arms() & mask) != 0 ? 1 : 0;
        if (movedAt == Long.MIN_VALUE || now < movedAt || now - movedAt >= 3) return end;
        float start = (priorArms & mask) != 0 ? 1 : 0;
        float t = (now - movedAt + partial) / 3F;
        return start + (end - start) * t * t * (3F - 2F * t);
    }

    @Override public void onLoad() {
        super.onLoad();
        // A freshly mounted machine may have received a real edge before
        // NeoForge invoked onLoad. Never erase the mount's first contact.
        if (!mounted) {
            orientation = null;
            sampleAt = Long.MIN_VALUE;
            known = false;
        }
        mounted = false;
        if (level instanceof ServerLevel server) wake(server);
    }

    private void wake(ServerLevel server) {
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    private void settle(ServerLevel server, Witness next) {
        if (cycle.equals(next)) return;
        cycle = next;
        server.blockEntityChanged(worldPosition);
    }

    void mount(ServerLevel server) {
        mounted = true;
        capture(server);
    }

    void sample(ServerLevel server) {
        if (capture(server)) wake(server);
    }

    private boolean capture(ServerLevel server) {
        long now = server.getGameTime();
        var front = getBlockState().getValue(WitnessRelayBlock.FACING);
        boolean turned = orientation != null && front != orientation;
        boolean advanced = false;
        if (turned) {
            edges = 0;
            staged = false;
            known = false;
            settle(server, cycle.clear());
        }
        if (sampleAt != now) {
            if (!turned && (sampleAt != Long.MIN_VALUE || staged)) {
                // A persisted last edge is processed once, on the next
                // loaded tick. A high input at load alone is not an edge.
                var next = cycle.tick(pins, edges, staged || known);
                advanced = !cycle.equals(next) || staged;
                settle(server, next);
                if (staged) server.blockEntityChanged(worldPosition);
            }
            sampleAt = now;
            edges = 0;
            staged = false;
        }
        int received = 0;
        boolean visible = true;
        for (int i = 0; i < 3; i++) {
            Direction side = i == 0 ? front.getCounterClockWise() : i == 1 ? front.getClockWise() : front.getOpposite();
            var neighbour = worldPosition.relative(side);
            if (!server.isAreaLoaded(neighbour, 1)) {
                visible = false;
                break;
            }
            if (server.hasSignal(neighbour, side)) received |= 1 << i;
        }

        boolean changed = orientation != front || known != visible || visible && received != pins;
        orientation = front;
        if (!visible) {
            settle(server, cycle.tick(0, 0, false));
            pins = edges = 0;
            staged = false;
        } else {
            if (known) edges |= received & ~pins;
            pins = received;
            if (changed) staged = true;
        }
        known = visible;
        if (changed) server.blockEntityChanged(worldPosition);
        return changed || advanced;
    }

    /// The operator deliberately acknowledges an alarm at the center latch.
    /// Re-dialling is permitted only between cycles.
    boolean adjust(ServerLevel server, int control, int delta, int preset) {
        capture(server);
        if (control != 0 && (cycle.moving() || cycle.passing() || cycle.tripped() || edges != 0)) return false;
        var replacement = switch (control) {
            case 1 -> cycle.knob(delta);
            case 2 -> Witness.parked(cycle.mode(), preset > 0 ? preset
                    : 1 + Math.floorMod(cycle.beats() - 1 + delta, Witness.MAX));
            default -> cycle.clear();
        };
        edges = 0;
        staged = known;
        settle(server, replacement);
        server.blockEntityChanged(worldPosition);
        wake(server);
        return true;
    }

    void tick(ServerLevel server) {
        capture(server);
        var state = getBlockState();
        var source = (WitnessRelayBlock)state.getBlock();
        var next = state.setValue(WitnessRelayBlock.FLAG, cycle.tripped() ? 2 : cycle.passing() ? 1 : 0);
        // Do not broadcast the travelling needle every tick. It follows the
        // game clock locally until a contact or a trip changes the mechanism.
        int mark = cycle.packed() & ~((1023 << 10) | (7 << 20));
        int view = pins | (known ? 8 : 0);
        boolean update = mark != shown || view != shownPins;
        shown = mark;
        shownPins = view;
        int previous = levelOut;
        levelOut = cycle.signal();
        if (next != state) {
            server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            source.notifyPins(server, worldPosition, state, next);
        } else if (update) {
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        if (previous != levelOut) ComparatorOutput.updateTransport(server, worldPosition, source);
        if (cycle.moving() || staged) wake(server);
        else if (!known) server.scheduleTick(worldPosition, source, 8);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("clutch", cycle.packed());
        if (staged && known) out.putInt("frame", pins | edges << 3);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        int previousArms = arms();
        cycle = Witness.restore(in.getIntOr("clutch", Witness.DEFAULT.packed()));
        int frame = in.getIntOr("frame", -1);
        int lamps = in.getIntOr("lamps", 0);
        staged = frame >= 0 && frame < 64;
        edges = staged ? frame >>> 3 : 0;
        pins = (staged ? frame : lamps) & 7;
        known = (lamps & 8) != 0;
        levelOut = cycle.signal();
        sampleAt = Long.MIN_VALUE;
        stamp = in.getLongOr("stamp", Long.MIN_VALUE);
        if (previousArms != arms() && level != null && level.isClientSide()) {
            priorArms = previousArms;
            movedAt = level.getGameTime();
        }
        orientation = null;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("clutch", cycle.packed());
        tag.putInt("lamps", pins | (known ? 8 : 0));
        if (cycle.left() > 0 && level != null) tag.putLong("stamp", level.getGameTime());
        return tag;
    }
}
