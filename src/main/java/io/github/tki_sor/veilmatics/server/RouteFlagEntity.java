package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.SightLane;
import io.github.tki_sor.veilmatics.simulation.SightLane.Face;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock.Watch;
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

/// Read the public tower flags through contiguous, ticking service frames.
/// No inventories, machine queries, graph searches or chunk tickets. Only
/// the two visible indicators are synchronized; the watch lives in the block.
public final class RouteFlagEntity extends BlockEntity {
    private static final int STRIDE = 10;
    private final SightLane left = new SightLane(), right = new SightLane();
    private Face port = Face.EMPTY, starboard = Face.EMPTY;
    private long portMoved = Long.MIN_VALUE, starboardMoved = Long.MIN_VALUE;
    private float lastPort, lastStarboard;
    private long polled = Long.MIN_VALUE;

    public RouteFlagEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ROUTE_INDICATOR.get(), pos, state);
    }

    public Face side(boolean rightHand) { return rightHand ? starboard : port; }

    public float angle(boolean rightHand, long tick, float partial) {
        long began = rightHand ? starboardMoved : portMoved;
        float end = side(rightHand).raised() ? 1 : 0;
        if (began == Long.MIN_VALUE || tick < began || tick - began >= 5) return end;
        float from = rightHand ? lastStarboard : lastPort;
        float t = (tick - began + partial) / 5;
        return from + (end - from) * t * t * (3 - 2 * t);
    }

    int strength() { return Math.min(15, port.matches() + starboard.matches()); }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            polled = Long.MIN_VALUE;
            left.release();
            right.release();
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }
    }

    void tick(ServerLevel server) {
        refresh(server, 0, false);
        // Spread posts mounted on long decks across different frames.
        int next = STRIDE - Math.floorMod(server.getGameTime() + worldPosition.hashCode(), STRIDE);
        server.scheduleTick(worldPosition, getBlockState().getBlock(), next);
    }

    /// A player's nudge advances through the matching sockets on that side.
    /// Do not let repeated interaction rescan a corridor many times per tick.
    void refresh(ServerLevel server, int advance, boolean retuned) {
        var state = getBlockState();
        long now = server.getGameTime();
        if (retuned) {
            left.release();
            right.release();
        }
        boolean first = polled == Long.MIN_VALUE;
        if (now != polled || retuned) {
            polled = now;
            var front = state.getValue(RouteFlagBlock.FACING);
            var watch = state.getValue(LineSemaphoreBlock.WATCH);
            left.begin();
            right.begin();
            var floor = worldPosition.below();
            var mount = PowerCableBlock.loaded(server, floor);
            if (mount != null && RouteFlagBlock.carries(mount, front.getClockWise().getAxis())) {
                scan(server, floor, front.getCounterClockWise(), watch, left);
                scan(server, floor, front.getClockWise(), watch, right);
            }
        }
        var a = left.face(now, advance < 0);
        var b = right.face(now, advance > 0);
        boolean changed = !a.equals(port) || !b.equals(starboard);
        int previous = strength();
        port = a;
        starboard = b;
        int mask = (a.raised() ? 1 : 0) | (b.raised() ? 2 : 0);
        var next = state.setValue(RouteFlagBlock.ARMS, mask);
        if (next != state) {
            server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        } else if (changed) {
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        if (first || previous != strength()) ComparatorOutput.updateTransport(server, worldPosition, next.getBlock());
    }

    private static void scan(ServerLevel server, BlockPos base, Direction line, Watch filter, SightLane lane) {
        var bay = base.mutable();
        var tap = base.mutable();
        var near = line.getCounterClockWise();
        var far = line.getClockWise();
        for (int n = 1; n <= SightLane.RANGE; n++) {
            bay.move(line);
            var span = PowerCableBlock.loaded(server, bay);
            if (span == null || !PowerCableBlock.activePosition(server, bay)) {
                lane.partial();
                break;
            }
            if (!RouteFlagBlock.carries(span, line.getAxis())) {
                if (span.getBlock() instanceof LineSemaphoreBlock) read(span, n, SightLane.END, filter, lane);
                break;
            }
            socket(server, tap.setWithOffset(bay, Direction.UP), n, SightLane.TOP, filter, lane);
            socket(server, tap.setWithOffset(bay, Direction.DOWN), n, SightLane.UNDER, filter, lane);
            socket(server, tap.setWithOffset(bay, near), n, SightLane.PORT, filter, lane);
            socket(server, tap.setWithOffset(bay, far), n, SightLane.STARBOARD, filter, lane);
        }
    }

    private static void socket(ServerLevel server, BlockPos pos, int n, int tap, Watch filter, SightLane lane) {
        var post = PowerCableBlock.loaded(server, pos);
        if (post == null) lane.partial();
        else if (post.getBlock() instanceof LineSemaphoreBlock) {
            if (PowerCableBlock.activePosition(server, pos)) read(post, n, tap, filter, lane);
            else lane.partial();
        }
    }

    private static void read(BlockState source, int n, int tap, Watch filter, SightLane lane) {
        var flag = source.getValue(LineSemaphoreBlock.FLAG);
        // In follow mode, honor the tower's own redstone condition, even
        // when the operator selected 'quiet' on that individual tower.
        var selector = filter == Watch.QUIET ? source.getValue(LineSemaphoreBlock.WATCH) : filter;
        lane.observe(n, tap, flag.signal(), selector.accepts(flag));
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        var a = Face.read(in.getIntOr("port", 0));
        var b = Face.read(in.getIntOr("starboard", 0));
        if (level != null && level.isClientSide()) {
            long now = level.getGameTime();
            if (a.raised() != port.raised()) {
                lastPort = angle(false, now, 0);
                portMoved = now;
            }
            if (b.raised() != starboard.raised()) {
                lastStarboard = angle(true, now, 0);
                starboardMoved = now;
            }
        }
        port = a;
        starboard = b;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("port", port.packed());
        tag.putInt("starboard", starboard.packed());
        return tag;
    }
}
