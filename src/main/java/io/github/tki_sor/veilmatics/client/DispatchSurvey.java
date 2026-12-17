package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.FreightDispatcherBlock;
import io.github.tki_sor.veilmatics.server.FreightDispatcherEntity;
import io.github.tki_sor.veilmatics.server.FreightHubEntity;
import io.github.tki_sor.veilmatics.server.RopeTurnBlock;
import io.github.tki_sor.veilmatics.server.RopeTurnEntity;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The public line from the copper loading shoe to the terminal hub.
/// No access to a shipment label, a private inventory or a missing chunk.
/// At most four stations and two linked trays per inspection and tick.
public final class DispatchSurvey {
    private static final int MINT = 0xff72e6c5, COPPER = 0xffffb567;
    private static WeakReference<FreightDispatcherEntity> probe = new WeakReference<>(null);
    private static long until;
    private static @Nullable Path last;
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);

    private DispatchSurvey() {}

    /// Each span points in the loaded direction, not necessarily from the drive.
    public record Run(RopeSpan first, @Nullable RopeSpan next, int dial) {}

    private record Leg(BlockPos base, Direction face, RopeSpan wire) {}
    private record Path(long tick, BlockPos desk, BlockState state, @Nullable Leg first, @Nullable Leg second,
                        BlockPos stop, @Nullable Run run, boolean visible) {}

    private static Path trace(ClientLevel level, BlockPos desk, BlockState state) {
        var cached = last;
        long tick = level.getGameTime();
        if (cached != null && world.get() == level && cached.tick == tick && cached.desk.equals(desk)
                && cached.state == state) return cached;

        var face = state.getValue(FreightDispatcherBlock.FACING);
        var at = desk.relative(face);
        Leg first = null, second = null;
        boolean complete = false;
        for (int i = 0; i < 2; i++) {
            if (!ChunkView.loaded(level, at) || !(level.getBlockEntity(at) instanceof RopewayStationEntity post)
                    || post.span() == null || i == 0 && post.face() != face) break;
            // A station sitting on a relay takes freight from its partner
            // instead of the machine mounted behind it.
            if (i == 0 && level.getBlockState(at.below()).getBlock() instanceof RopeTurnBlock) {
                at = at.below();
                break;
            }
            var leg = new Leg(at, post.face(), post.span());
            if (i == 0) first = leg;
            else second = leg;
            at = post.target();
            if (!ChunkView.loaded(level, at) || !(level.getBlockEntity(at) instanceof RopewayStationEntity other)
                    || !post.pairedWith(other)) break;
            at = at.below();
            if (!ChunkView.loaded(level, at)) break;
            if (level.getBlockEntity(at) instanceof FreightHubEntity) {
                complete = true;
                break;
            }
            if (i != 0 || !(level.getBlockEntity(at) instanceof RopeTurnEntity tray)) break;
            var peer = at.relative(tray.face());
            if (!RopeTurnEntity.opposite(level, at, tray.face())) {
                at = peer;
                break;
            }
            at = peer.above();
        }
        if (world.get() != level) world = new WeakReference<>(level);
        var run = complete && first != null
                ? new Run(first.wire, second == null ? null : second.wire, state.getValue(FreightDispatcherBlock.LOT)) : null;
        return last = new Path(tick, desk.immutable(), state, first, second, at, run, ChunkView.loaded(level, at));
    }

    public static @Nullable Run measured() {
        var level = Minecraft.getInstance().level;
        var device = probe.get();
        if (level == null || device == null || level != device.getLevel() || device.isRemoved()
                || level.getGameTime() > until || !ChunkView.loaded(level, device.getBlockPos())
                || level.getBlockEntity(device.getBlockPos()) != device) return null;
        return trace(level, device.getBlockPos(), device.getBlockState()).run;
    }

    static void draw(ClientLevel level, BlockPos at, BlockState state, boolean measuring) {
        var path = trace(level, at, state);
        if (measuring && level.getBlockEntity(at) instanceof FreightDispatcherEntity device) {
            if (device != probe.get()) probe = new WeakReference<>(device);
            until = level.getGameTime() + 1200;
        }
        var face = state.getValue(FreightDispatcherBlock.FACING);
        var centre = Vec3.atCenterOf(at);
        arrow(centre.relative(face,.21), centre.relative(face,.86), COPPER);
        if (path.first != null) {
            cable(path.first);
            if (path.second != null) {
                var a = eye(path.first, path.first.wire.run());
                var b = eye(path.second, 0);
                var deck = Vec3.atCenterOf(path.second.base.below());
                var lower = new Vec3(a.x, deck.y, a.z);
                arrow(a, lower, COPPER);
                arrow(lower, deck, MINT);
                arrow(deck, b, COPPER);
                cable(path.second);
            }
        }
        var stop = path.stop;
        if (!path.visible || stop.getY() > WorkshopCutaway.ceiling()) return;
        if (path.run != null && path.first != null) {
            var end = path.second == null ? path.first : path.second;
            arrow(eye(end, end.wire.run()), Vec3.atCenterOf(stop), MINT);
        }
        int edge = path.run != null ? MINT : COPPER;
        Gizmos.cuboid(new AABB(stop).deflate(.04), GizmoStyle.strokeAndFill(edge, 1.5F, 0)).setAlwaysOnTop();
    }

    private static Vec3 eye(Leg leg, double d) {
        return Vec3.atBottomCenterOf(leg.base).relative(leg.face, d).add(0, leg.wire.height(d), 0);
    }

    private static void cable(Leg leg) {
        int count = Math.clamp(leg.wire.run() / 2, 1, 12);
        double stride = (double)leg.wire.run() / count;
        for (int i = 0; i < count; i++)
            arrow(eye(leg, stride*(i+.16)), eye(leg, stride*(i+.78)), MINT);
    }

    private static void arrow(Vec3 a, Vec3 b, int color) {
        if (Math.max(a.y, b.y) > WorkshopCutaway.ceiling()+1.0) return;
        Gizmos.line(a, b, 0xb812232b, 3.25F).setAlwaysOnTop();
        Gizmos.arrow(a, b, color, 1.55F).setAlwaysOnTop();
    }
}
