package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.BranchBeam;
import io.github.tki_sor.veilmatics.simulation.BranchBeam.Ratio;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// Only the observation head is attached to the line. The two exits and
/// the control contact remain independent of the hydraulic transaction.
public final class SplitYoke extends PipePickup {
    private final BranchBeam beam = new BranchBeam();
    private Ratio ratio = Ratio.EVEN;
    private final long[] pending = new long[6];
    private static final int AUTO = -1;
    private int fixed = AUTO, pair = AUTO, source, strength, visual;
    private boolean pilot, hot, pulsed, resume;
    private float from, to;
    private long swing;

    public SplitYoke(BlockPos pos, BlockState state) {
        super(ContentRegistry.YOKE_PIVOT.get(), pos, state);
    }

    @Override void onMove() {
        // Never erase the recorded balance on a normal chunk close.
        if (mounted == null) return;
        pulsed = false;
    }

    private void forget() {
        beam.clear();
        resume = pulsed = false;
        Arrays.fill(pending,0);
        source = 0;
    }

    @Override void receive(ServerLevel server, Direction face, boolean outward, boolean lava, int mb) {
        if (mb <= 0) return;
        if (lava != hot) {
            forget();
            hot = lava;
        }
        int side = face.ordinal();
        if (outward) pending[side] = Math.min(BranchBeam.LIMIT, pending[side]+mb);
        else source |= 1 << side;
        if (!pulsed) {
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
            server.blockEntityChanged(worldPosition);
            pulsed = true;
        }
    }

    private static int key(int a, int b) { return a | b << 3; }
    private static int bits(int code) { return (1 << (code & 7)) | (1 << (code >>> 3)); }
    private static boolean valid(int pair) {
        return pair >= 0 && (pair & 7) < 6 && (pair >>> 3) < 6 && (pair & 7) != (pair >>> 3);
    }
    private static boolean available(int ports, int selected) {
        return valid(selected) && (bits(selected) & ports) == bits(selected);
    }

    private @Nullable BlockState host(ServerLevel server) {
        return mounted == null ? null : PowerCableBlock.loaded(server, worldPosition.relative(mounted));
    }

    /// A shuttle has named A/B throws. On an open tee the single inlet
    /// identifies the other two automatically; a larger manifold needs an
    /// explicit pair. Never guess a preferred branch from a lone output.
    private int recognize(@Nullable BlockState host, int ports, boolean valve) {
        if (Integer.bitCount(ports) < 3) return AUTO;
        if (valve && host != null) {
            return key(host.getValue(ShuttleValveBlock.REST).ordinal(),
                    host.getValue(ShuttleValveBlock.SHIFT).ordinal());
        }
        if (valid(fixed)) return available(ports,fixed) ? fixed : AUTO;
        if (!pilot && available(ports,pair)) return pair;
        if (Integer.bitCount(source) == 1 && (ports & source) != 0 && Integer.bitCount(ports) == 3) {
            int set = ports & ~source;
            return key(Integer.numberOfTrailingZeros(set), Integer.numberOfTrailingZeros(set & (set-1)));
        }
        return AUTO;
    }

    int choice() { return fixed; }
    Ratio ratio() { return ratio; }

    /// Never save an inferred pair as a manual choice. A new tee must learn
    /// its own inlet and a shuttle must start with its actual A and B throws.
    void setChoice(ServerLevel server, int selected, Ratio teeth) {
        fixed = valid(selected) ? selected : AUTO;
        ratio = teeth;
        server.blockEntityChanged(worldPosition);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    private int nextPair(int ports) {
        for (int n = fixed + 1; n < 48; n++) if (available(ports,n)) return n;
        return AUTO;
    }

    @Override void tick(ServerLevel server, BlockState state) {
        var pipe = host(server);
        // A temporarily inaccessible neighbouring chunk is not a new
        // fitting. Suspend its output without discarding the pair.
        boolean offline = pipe == null || mounted == null
                || !PowerCableBlock.activePosition(server, worldPosition.relative(mounted));
        if (offline) {
            publish(server,state,false);
            if (mounted != null) server.scheduleTick(worldPosition,state.getBlock(),40);
            return;
        }

        long now = server.getGameTime();
        boolean valve = pipe.getBlock() instanceof ShuttleValveBlock;
        int next = recognize(pipe, options(server), valve);
        boolean changed = pair != next || valve != pilot;
        if (changed) {
            beam.clear();
            resume = false;
            pair = next;
            pilot = valve;
        }
        if (valid(pair)) {
            if (resume && pilot) beam.arm(now);
            resume = false;
            beam.settle(now, ratio, pilot, pending[pair & 7], pending[pair >>> 3]);
        }
        if (changed || pulsed || source != 0) {
            Arrays.fill(pending,0);
            source = 0;
            pulsed = false;
            server.blockEntityChanged(worldPosition);
        }
        publish(server,state,valid(pair));
        if (valid(pair) && beam.pending()) server.scheduleTick(worldPosition,state.getBlock(),1);
    }

    private void publish(ServerLevel server, BlockState state, boolean linked) {
        int before = strength;
        strength = linked ? beam.indication() : 0;
        boolean powered = linked && beam.second();
        int next = strength | ratio.ordinal() << 4 | (linked ? 128 : 0) | (hot ? 256 : 0)
                | (linked && beam.rest() ? 512 : 0) | (pilot ? 1024 : 0);
        boolean redraw = visual != next;
        visual = next;
        var settled = state.setValue(SplitYokeBlock.POWERED,powered);
        if (settled != state) {
            server.setBlock(worldPosition,settled,Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            FlowVaneBlock.notifyTerminal(server,worldPosition,settled);
            var seat = worldPosition.relative(state.getValue(SplitYokeBlock.FACING));
            if (server.isLoaded(seat)) server.neighborChanged(seat,state.getBlock(),null);
            server.blockEntityChanged(worldPosition);
        } else if (redraw) server.sendBlockUpdated(worldPosition,state,state,Block.UPDATE_CLIENTS);
        if (before != strength) ComparatorOutput.updateTransport(server,worldPosition,state.getBlock());
    }

    public int signal() { return strength; }
    public int visual() { return visual; }
    public float needle(long now, float partial) {
        float t = Math.clamp((now-swing+partial)/5F,0,1);
        return from+(to-from)*t*t*(3-2*t);
    }

    Component turn(ServerLevel server, boolean setting) {
        tick(server,getBlockState());
        if (setting && pilot && valid(pair)) {
            beam.prime(ratio,server.getGameTime(),!beam.second());
        } else {
            if (setting) {
                fixed = nextPair(options(server));
                pair = fixed;
            } else ratio = ratio.next();
            forget();
        }
        server.blockEntityChanged(worldPosition);
        tick(server,getBlockState());
        return reading(server);
    }

    private static Component face(int index) {
        return Component.translatable("factory.veilmatics.side." + FluidPipeBlock.SIDES[index].getSerializedName());
    }
    Component reading(ServerLevel server) {
        int ports = options(server);
        String goal = ratio.a + ":" + ratio.b;
        if (!available(ports,pair) || Integer.bitCount(ports) < 3) {
            if (valid(fixed) && !pilot)
                return SplitYokeBlock.text("disconnected",face(fixed & 7),face(fixed >>> 3));
            return SplitYokeBlock.text(Integer.bitCount(ports)<3 ? "absent" : "auto",goal);
        }
        String key = pilot ? beam.rest() ? "rest" : "target" : fixed == AUTO ? "passive" : "manual";
        return SplitYokeBlock.text("scale",goal,face(pair & 7),beam.a(),face(pair >>> 3),beam.b(),
                SplitYokeBlock.text(key,beam.second() ? "B" : "A"));
    }

    @Override protected void loadAdditional(ValueInput data) {
        super.loadAdditional(data);
        int view = data.getIntOr("scales",-1);
        if (view >= 0) {
            long now = level == null ? 0 : level.getGameTime();
            from = needle(now,0);
            visual = view;
            int mark = visual & 15;
            to = mark == 0 ? 0 : (mark-8)/7F;
            swing = now;
            return;
        }
        ratio = Ratio.read(data.getIntOr("teeth",0));
        fixed = data.getIntOr("choice",AUTO);
        if (!valid(fixed)) fixed = AUTO;
        pair = data.getIntOr("fork",AUTO);
        if (!valid(pair)) pair = AUTO;
        pilot = data.getBooleanOr("pilot",false);
        hot = data.getBooleanOr("lava",false);
        resume = data.getBooleanOr("try",false);
        beam.restore(ratio,data.getLongOr("a",0L),data.getLongOr("b",0L),
                data.getIntOr("offset",0),data.getBooleanOr("bNext",false));
        source = data.getIntOr("source",0) & 63;
        for (int i=0;i<6;i++) pending[i] = Math.clamp(data.getLongOr("seat"+i,0L),0L,BranchBeam.LIMIT);
        pulsed = source != 0;
        for (long mark : pending) if (mark > 0) pulsed = true;
    }

    @Override protected void saveAdditional(ValueOutput data) {
        super.saveAdditional(data);
        data.putInt("teeth",ratio.ordinal());
        data.putInt("choice",fixed);
        data.putInt("fork",pair);
        data.putBoolean("pilot",pilot);
        data.putBoolean("lava",hot);
        data.putBoolean("try",beam.checking());
        data.putBoolean("bNext",beam.second());
        data.putInt("offset",beam.balance());
        data.putLong("a",beam.a());
        data.putLong("b",beam.b());
        if (source != 0) data.putInt("source",source);
        for (int i=0;i<6;i++) if (pending[i] > 0) data.putLong("seat"+i,pending[i]);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("scales", visual);
        return tag;
    }
}
