package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import io.github.tki_sor.veilmatics.simulation.GravityRule.Stack;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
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

/// There is one brake, one mass and one energy account, even on an eight-storey
/// shaft. The rail blocks above it own no ticking entities or inventories.
public final class Counterweight extends BlockEntity {
    private int weight;
    private int lastJ;
    private long lastRise = -1;
    private long lastFall = -1;
    private int published = -1;
    private long sentAt = -1;
    private int comparator = -1;

    private int marker;
    private long changed = -1;
    private float oldHeight;
    private int glide;

    public Counterweight(BlockPos pos, BlockState state) {
        super(ContentRegistry.COUNTERWEIGHT.get(), pos, state);
    }

    public int joules() { return weight / 5; }
    int weight() { return weight; }

    int liftW(long now) {
        return rising(now) && !falling(now) ? lastJ * 20 / PowerWindow.TICKS : 0;
    }

    GravityRule.Phase state(ServerLevel level, Stack rack) {
        long now = level.getGameTime();
        if (rack.braked(weight)) return GravityRule.Phase.BRAKE;
        if (rack.height() == 0) return GravityRule.Phase.EMPTY;
        if (!GravityWinchBlock.free(level, worldPosition)) return GravityRule.Phase.LOCKED;
        if (falling(now)) return GravityRule.Phase.LOWER;
        if (rising(now)) return GravityRule.Phase.RAISE;
        if (rack.latch() != 0 && rack.available(weight) == 0 && joules() == rack.reserve()) return GravityRule.Phase.HELD;
        return rack.request(weight) == 0 ? GravityRule.Phase.FULL : GravityRule.Phase.WIND;
    }

    boolean rising(long tick) { return recent(lastRise, tick); }
    boolean falling(long tick) { return recent(lastFall, tick); }

    private static boolean recent(long then, long now) {
        return then >= 0 && now >= then && now - then < PowerWindow.TICKS;
    }

    /// All the guides share the base's chunk. Do not trust a cached height when
    /// supplying a load: the upper stop can move between two draws in one tick.
    public Stack rack(ServerLevel server) {
        var chunk = server.getChunkSource().getChunkNow(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
        if (chunk == null) return Stack.EMPTY;
        var cursor = worldPosition.mutable();
        int frames = 0, lock = 0;
        while (frames < GravityRule.LEVELS) {
            cursor.move(Direction.UP);
            if (!server.isInWorldBounds(cursor)) break;
            var rail = chunk.getBlockState(cursor);
            if (!(rail.getBlock() instanceof WeightFrameBlock)) break;
            frames++;
            if (rail.getValue(WeightFrameBlock.CATCH)) {
                boolean open = WeightFrameBlock.released(server, cursor);
                if (!open) lock = frames;
                if (rail.getValue(WeightFrameBlock.OPEN) != open)
                    server.scheduleTick(cursor.immutable(), rail.getBlock(), 1);
            }
        }
        return frames == 0 ? Stack.EMPTY : new Stack(frames, lock);
    }

    void raise(ServerLevel server, Stack rack, int supplied) {
        weight = rack.raised(weight, supplied);
        lastRise = server.getGameTime();
        lastJ = supplied;
        setChanged();
        refresh(server, rack);
    }

    void lower(ServerLevel server, Stack rack, int amount) {
        weight = rack.lowered(weight, amount);
        lastFall = server.getGameTime();
        setChanged();
        refresh(server, rack);
        GravityWinchBlock.wake(server, worldPosition);
    }

    void refresh(ServerLevel server, Stack rack) {
        int view = rack.display(weight);
        long now = server.getGameTime();
        if (published != view && (published < 0 || (published >>> 11) != (view >>> 11)
                || now - sentAt >= 4 || rack.available(weight) == 0 || rack.request(weight) == 0)) {
            published = view;
            sentAt = now;
            var state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        int signal = rack.signal(weight);
        if (comparator != signal) {
            comparator = signal;
            ComparatorOutput.update(server, worldPosition, getBlockState().getBlock());
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel server)
            server.scheduleTick(worldPosition, getBlockState().getBlock(), PowerWindow.TICKS,
                    net.minecraft.world.ticks.TickPriority.VERY_LOW);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (weight > 0) output.putInt("weight", weight);
        if (lastRise >= 0) output.putLong("rise", lastRise);
        if (lastJ > 0) output.putInt("riseJ", lastJ);
        if (lastFall >= 0) output.putLong("fall", lastFall);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        weight = Math.clamp(input.getIntOr("weight", 0), 0, GravityRule.MAX_WEIGHT);
        lastRise = input.getLongOr("rise", -1);
        lastJ = Math.clamp(input.getIntOr("riseJ", 0), 0, GravityRule.HOIST_J);
        lastFall = input.getLongOr("fall", -1);
        int next = input.getIntOr("winch", 0);
        if (marker != next) {
            var level = getLevel();
            moveTo(next, level != null && level.isClientSide() ? level.getGameTime() : -1);
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider provider) {
        var tag = new CompoundTag();
        if (getLevel() instanceof ServerLevel server) tag.putInt("winch", rack(server).display(weight));
        return tag;
    }

    public int marker() { return marker; }

    /// Start with the packet, not the first visible frame. Panning back to a
    /// stopped tower must not replay a lift that finished outside the viewport.
    private void moveTo(int next, long now) {
        boolean snap = changed < 0 || now < changed || GravityRule.height(marker) != GravityRule.height(next)
                || GravityRule.braked(marker) || GravityRule.braked(next);
        oldHeight = snap ? GravityRule.blocks(next) : height(now, 0);
        glide = snap ? 0 : (int)Math.clamp(now - changed, 2L, (long)PowerWindow.TICKS);
        marker = next;
        changed = now;
    }

    public float height(long now, float part) {
        float goal = GravityRule.blocks(marker);
        if (glide == 0 || now < changed || now - changed >= glide) return goal;
        float progress = (now - changed + part) / glide;
        return oldHeight + (goal - oldHeight) * progress;
    }
}
