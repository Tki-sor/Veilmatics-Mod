package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// One sparse record per occupied cell. No ticker, no queued fluid inventory:
/// energy, water and steam only exist in their real reservoirs. Transaction
/// receipts ride a two-byte vanilla block event, never the persistent tag.
public final class LoomContents {
    public static final int LIMIT = 27;
    private static final int PULSE = 128;
    private static final LoomPart.Kind[] KINDS = LoomPart.Kind.values();
    private final BlockEntity owner;
    private List<LoomPart> layout = List.of();
    private VoxelShape outline = Shapes.empty();
    private Receipt[] receipts = {};
    private byte[] signals = {};
    boolean hasSignal() { return signals.length != 0; }
    public int signal(int i) { return i >= 0 && i < signals.length ? signals[i] : 0; }
    void setSignal(int i, int strength) { signals[i] = (byte)strength; }
    private int next = 1;
    private boolean released;

    public LoomContents(BlockEntity owner) { this.owner = owner; }
    public List<LoomPart> parts() { return layout; }
    public BlockEntity owner() { return owner; }
    public VoxelShape shape() { return geometry().outline(); }

    /// Derived, immutable geometry is re-used by the renderer, picks, collision
    /// and the inset conveyor. Only re-evaluate a bend after a neighbour's
    /// layout changes. At most six loaded neighbours, no graph walk.
    public record Geometry(List<LoomGeometry.Form> forms, List<Integer> joints, VoxelShape outline, int gauges,
                           List<LoomBrace> braces) {}
    private Geometry geometry;
    private final BlockState[] shell = new BlockState[6];
    private final ArrayList<List<LoomPart>> peers = new ArrayList<>(java.util.Collections.nCopies(6, List.of()));
    private long surveyed = Long.MIN_VALUE;

    public Geometry geometry() {
        var level = owner.getLevel();
        if (level == null || layout.isEmpty()) return new Geometry(List.of(),List.of(),outline,0,List.of());
        long now = level.getGameTime();
        if (geometry != null && surveyed == now) return geometry;
        surveyed = now;
        boolean dirty = geometry == null;
        var pos = owner.getBlockPos();
        for (var d : Conduits.FACES) {
            var peer = pos.relative(d);
            var state = PowerCableBlock.loaded(level,peer);
            int i = d.ordinal();
            boolean compound = state != null && Conduits.is(state);
            var previous = peers.get(i);
            List<LoomPart> parts = compound ? Conduits.at(level,peer) :
                    state == shell[i] ? previous : Conduits.preview(level,peer);
            dirty |= previous != parts || shell[i] != state;
            peers.set(i,parts);
            shell[i] = state;
        }
        if (!dirty) return geometry;
        var forms = new ArrayList<LoomGeometry.Form>(layout.size());
        var ends = new ArrayList<Integer>(layout.size());
        VoxelShape union = Shapes.empty();
        for (var p : layout) {
            var form = Conduits.form(layout,p,d -> peers.get(d.ordinal()));
            int hardware = 0;
            for (var d : Conduits.FACES) {
                int bit = LoomPart.bit(d);
                if ((p.sides() & bit) == 0) continue;
                var peer = peers.get(d.ordinal());
                if (LoomLinks.mate(layout,peer,p,d) < 0) hardware |= bit;
            }
            ends.add(hardware);
            forms.add(form);
            union = Shapes.or(union,form.outline());
        }
        return geometry = new Geometry(List.copyOf(forms),List.copyOf(ends),union,
                LoomGauge.bands(owner.getBlockState(), layout, shell), LoomBrace.shoes(owner.getBlockState(),layout,forms,shell));
    }
    int next() { return next; }

    public static final class Receipt {
        private long time = Long.MIN_VALUE / 2;
        private int value, in, out;
        public long time() { return time; }
        public int value() { return value; }
        public int in() { return in; }
        public int out() { return out; }
        private void apply(long now, int amount, int from, int to) {
            if (time != now || value < 0 != amount < 0) {
                in = out = 0;
                value = 0;
            }
            time = now;
            value = (int)Math.clamp((long)value + amount, -1_000_000_000, 1_000_000_000);
            in |= from;
            out |= to;
        }
    }

    public Receipt receipt(int index) { return receipts[index]; }

    private static int bit(Direction d) { return d == null ? 0 : LoomPart.bit(d); }
    private static int encode(Direction d) { return d == null ? 6 : d.ordinal(); }
    private static int decode(int n) { return n >= 6 ? 0 : 1 << n; }

    void flow(ServerLevel server, int id, int value, Direction from, Direction to) {
        if (value == 0) return;
        for (int i = 0; i < layout.size(); i++) {
            var part = layout.get(i);
            if (part.id() != id) continue;
            var r = receipts[i];
            long now = server.getGameTime();
            boolean send = now / 8 != r.time / 8 || r.value < 0 != value < 0
                    || (bit(from) & ~r.in) != 0 || (bit(to) & ~r.out) != 0;
            r.apply(now, value, bit(from), bit(to));
            if (send) {
                int intensity = switch (part.kind()) {
                    case CABLE -> 4000;
                    case WATER -> 200;
                    case STEAM -> 2000;
                    case SIGNAL -> 1;
                };
                int data = encode(from) | encode(to) << 3 | (value < 0 ? 64 : 0)
                        | (Math.abs((long)value) >= intensity ? 128 : 0);
                server.blockEvent(owner.getBlockPos(), owner.getBlockState().getBlock(), PULSE + i + ((id & 3) << 5), data);
            }
            return;
        }
    }

    public boolean event(int type, int data) {
        int i = type & 31;
        if (type < PULSE || type > 255 || i >= layout.size() ||
                (layout.get(i).id() & 3) != (type - PULSE) >> 5) return false;
        var level = owner.getLevel();
        if (level == null) return false;
        if (level.isClientSide()) {
            int amount = (data & 128) == 0 ? 1 : 2;
            receipts[i].apply(level.getGameTime(), (data & 64) == 0 ? amount : -amount,
                    decode(data & 7), decode((data >> 3) & 7));
        }
        return true;
    }

    /// Transaction staging point for M. Geometry and identity are available
    /// immediately, but neighbours only learn of the change at commit.
    public void stage(List<LoomPart> parts) {
        if (parts.size() > LIMIT) throw new IllegalArgumentException("crowded conduit");
        released = false;
        if (layout.equals(parts)) return;
        var changed = new ArrayList<LoomPart>(parts.size());
        var updated = new Receipt[parts.size()];
        VoxelShape combined = Shapes.empty();
        for (var part : parts) {
            if (!part.valid() || part.id() == Integer.MAX_VALUE) throw new IllegalArgumentException("conduit key");
            next = Math.max(next, part.id() + 1);
        }
        for (var part : parts) {
            if (part.id() == 0) part = part.withId(next++);
            for (var peer : changed)
                if (peer.id() == part.id()) throw new IllegalArgumentException("duplicate conduit");
            int i = layout.indexOf(part);
            updated[changed.size()] = i < 0 ? new Receipt() : receipts[i];
            combined = Shapes.or(combined, Conduits.shape(part));
            changed.add(part);
        }
        boolean wire = changed.stream().anyMatch(p -> p.kind() == LoomPart.Kind.SIGNAL);
        if ((hasSignal() || wire) && owner.getLevel() instanceof ServerLevel server)
            SignalLanes.around(server,owner.getBlockPos());
        var nextSignals = wire ? new byte[changed.size()] : new byte[0];
        if (wire) for (int i=0; i<changed.size(); i++) nextSignals[i] = (byte)signal(layout.indexOf(changed.get(i)));
        signals = nextSignals;
        layout = List.copyOf(changed);
        sockets = NO_SOCKETS;
        geometry = null;
        outline = combined;
        receipts = updated;
    }
    public void replace(List<LoomPart> parts) {
        stage(parts);
        invalidate();
    }
    public void invalidate() {
        geometry = null;
        if (owner.getLevel() instanceof ServerLevel server && !owner.isRemoved()) {
            var pos = owner.getBlockPos();
            owner.setChanged();
            if (owner instanceof ConduitHost host) host.conduitsChanged();
            var state = owner.getBlockState();
            FluidPipeBlock.refreshMachinePorts(server,pos,state);
            server.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            PowerCableBlock.refreshMachinePorts(server,pos,state);
            server.updateNeighborsAt(pos, state.getBlock());
            server.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }
    public List<LoomPart> release() {
        var old = layout;
        stage(List.of());
        released = true;
        return old;
    }
    public void drop(ServerLevel server) {
        if (released) return;
        for (var part : release()) Block.popResource(server, owner.getBlockPos(), part.kind().item().getDefaultInstance());
        if (owner.getBlockState().getBlock() instanceof SleevedPierBlock)
            Block.popResource(server,owner.getBlockPos(),ContentRegistry.PIER_COLUMN_ITEM.get().getDefaultInstance());
        if (owner.getBlockState().getValueOrElse(ConduitBlock.DECK, false))
            Block.popResource(server, owner.getBlockPos(), ConduitBlock.standalone(owner.getBlockState()).getBlock().asItem().getDefaultInstance());
    }

    private static final int[] NO_SOCKETS = {};
    private int[] sockets = NO_SOCKETS;

    public int socket(int index, Direction side) {
        return index >= 0 && index < sockets.length ? sockets[index] >> (side.ordinal()*2) & 3 : 0;
    }
    void stamp(net.minecraft.nbt.CompoundTag tag) {
        if (hasSignal()) {
            int mask = 0;
            for (int i=0; i<signals.length; i++) if (signals[i] > 0) mask |= 1 << i;
            if (mask != 0) tag.putInt("loom_indicator",mask);
        }
        if (!layout.isEmpty() && owner.getLevel() instanceof ServerLevel server)
            LoomContact.stamp(server,owner.getBlockPos(),layout,tag);
    }
    public void save(ValueOutput out) {
        if (layout.isEmpty()) return;
        int[] words = new int[1 + layout.size() * 3];
        words[0] = next;
        int i = 1;
        for (var part : layout) {
            words[i++] = part.id();
            words[i++] = part.kind().ordinal() | part.x() << 4 | part.y() << 8
                    | part.z() << 12 | (part.fixed() ? 65536 : 0);
            words[i++] = part.sides() | part.blocked() << 6 | part.input() << 12 | part.output() << 18;
        }
        out.putIntArray("loom", words);
    }
    public void load(ValueInput in) {
        int[] words = in.getIntArray("loom").orElse(null);
        if (words == null || words.length < 4 || words.length > 1 + LIMIT * 3 || words.length % 3 != 1) {
            stage(List.of());
            return;
        }
        var parts = new ArrayList<LoomPart>(words.length / 3);
        for (int i = 1; i < words.length; i += 3) {
            int id = words[i], p = words[i+1], f = words[i+2];
            if ((p & 15) >= KINDS.length || id < 1 || id == Integer.MAX_VALUE) return;
            var part = new LoomPart(id, KINDS[p & 15], p >> 4 & 15, p >> 8 & 15, p >> 12 & 15,
                    f & 63, f >> 6 & 63, f >> 12 & 63, f >> 18 & 63, (p & 65536) != 0);
            if (!part.valid()) return;
            for (var prior : parts) if (prior.id() == id) return;
            parts.add(part);
        }
        if (words[0] > 0 && words[0] < Integer.MAX_VALUE) next = words[0];
        stage(parts);
        int[] seats = in.getIntArray(LoomContact.KEY).orElse(NO_SOCKETS);
        sockets = seats.length == parts.size() ? seats : NO_SOCKETS;
        if (hasSignal() && (owner.getLevel() == null || owner.getLevel().isClientSide())) {
            int mask = in.getIntOr("loom_indicator",0);
            for (int i=0; i<signals.length; i++) signals[i] = (byte)(mask >>> i & 1);
        }
    }
}
