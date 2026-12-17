package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RopeMastBlock;
import io.github.tki_sor.veilmatics.server.RopeSurvey;
import io.github.tki_sor.veilmatics.simulation.RopeClearance;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// Survey the swept envelope, not just the upper wire. An open site has
/// dotted strings, a linked station shows stock arrows only on inspection.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RopeSurveyor {
    private static final int JADE = 0xFF64DFBE;
    private static final int AMBER = 0xFFFFC06C;
    private static final int BLOCKED = 0xFFFF7864;
    private static final String PREFIX = "survey.veilmatics.ropeway.";
    private static @Nullable BlockPos start;
    private static WeakReference<ClientLevel> owner = new WeakReference<>(null);
    private static long expires;
    private static WeakReference<RopewayStationEntity> reading = new WeakReference<>(null);
    private static long readUntil;

    /// Never look up another chunk, a private inventory, or an offline world.
    /// Show the drive station on the left even when inspecting the return end.
    public static @Nullable RopeSpan measured() {
        var level = Minecraft.getInstance().level;
        var station = reading.get();
        if (level == null || station == null || station.getLevel() != level || station.isRemoved()
                || level.getGameTime() > readUntil || !WorkshopPicking.loaded(level, station.getBlockPos())
                || level.getBlockEntity(station.getBlockPos()) != station) return null;
        var line = station.span();
        return line == null || station.drive() ? line : line.reverse();
    }
    private record Hint(Vec3 spot, int ink, Component text) {}
    private static @Nullable Hint note;

    private RopeSurveyor() {}

    @SubscribeEvent public static void network(RegisterClientPayloadHandlersEvent event) {
        event.register(RopeSurvey.TYPE, (message, context) -> {
            var level = Minecraft.getInstance().level;
            last = null;
            owner = new WeakReference<>(level);
            start = level != null && message.active() ? message.start() : null;
            expires = level == null ? 0 : level.getGameTime() + RopeSurvey.LIFETIME;
        });
    }

    @SubscribeEvent public static void draw(RenderFrameEvent.Pre event) {
        note = null;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (start != null && (level == null || level != owner.get() || level.getGameTime() > expires))
            start = null;
        if (level == null || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() != null
                || !mc.gameRenderer.gameRenderState().shouldRenderLevel) return;
        boolean overhead = CameraController.controlsActive();
        if (overhead && !CameraController.projectionReady()) return;
        var held = mc.player.getMainHandItem();
        boolean measuring = held.is(ContentRegistry.POWER_PROBE.get()) || mc.player.getOffhandItem().is(ContentRegistry.POWER_PROBE.get());
        if (!overhead && start == null && !measuring) return;
        BlockPos cursor = overhead ? WorkshopPicking.target()
                : mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
        if (cursor != null && WorkshopPicking.loaded(level, cursor)
                && level.getBlockState(cursor).getBlock() instanceof RopeMastBlock)
            cursor = RopeMastBlock.foot(level, cursor);
        if (start == null) {
            if (cursor == null || !WorkshopPicking.loaded(level, cursor)
                    || cursor.getY() > WorkshopCutaway.ceiling()) return;
            var state = level.getBlockState(cursor);
            if (state.is(ContentRegistry.RESTOCK_GAUGE.get())
                    && (measuring || CameraController.planning())) {
                StockSurvey.draw(level, cursor, state, measuring);
                return;
            }
            if (state.is(ContentRegistry.FREIGHT_DISPATCHER.get())
                    && (measuring || CameraController.planning())) {
                DispatchSurvey.draw(level, cursor, state, measuring);
                return;
            }
            if (!state.is(ContentRegistry.ROPEWAY_STATION.get())) return;
            if ((measuring || CameraController.planning())
                    && level.getBlockEntity(cursor) instanceof RopewayStationEntity post && post.span() != null) {
                if (measuring) {
                    if (reading.get() != post) reading = new WeakReference<>(post);
                    readUntil = level.getGameTime() + 1200;
                }
                sockets(cursor, post.face(), post.drive());
            }
            return;
        }
        if (!WorkshopPicking.loaded(level, start)) return;
        if (!(level.getBlockEntity(start) instanceof RopewayStationEntity station) || station.span() != null) {
            start = null;
            return;
        }
        if (start.getY() > WorkshopCutaway.ceiling()) return;
        var pivot = pin(start.above(RopeMastBlock.height(level, start)));
        Gizmos.point(pivot, AMBER, 7).setAlwaysOnTop();
        // Prefer the actual single-cell blueprint over the block it rests on.
        var plan = overhead ? WorkshopPlan.preview() : null;
        boolean placing = overhead && plan.size() == 1 && plan.getFirst().state().is(ContentRegistry.ROPEWAY_STATION.get());
        if (placing) cursor = plan.getFirst().pos();
        if (cursor == null || cursor.equals(start) || !WorkshopPicking.loaded(level, cursor)) return;
        if (!placing && !level.getBlockState(cursor).is(ContentRegistry.ROPEWAY_STATION.get())) {
            if (!held.isEmpty() && !held.is(ContentRegistry.ROPEWAY_STATION_ITEM.get())) return;
            cursor = cursor.above();
        }
        if (cursor.getY() > WorkshopCutaway.ceiling() || cursor.equals(start)
                || !WorkshopPicking.loaded(level, cursor) || !level.getWorldBorder().isWithinBounds(cursor)) return;
        survey(level, start, cursor);
    }

    /// One small terrain read per selection and tick, not 25 route checks
    /// on every rendered frame. No chunk lookup without a loaded check.
    private record Trace(long tick, BlockPos a, BlockPos b, int left, int right, @Nullable RopeSpan line,
                         @Nullable RopeSpan raised, List<BlockPos> rocks, boolean pending) {}
    private static @Nullable Trace last;

    private static Trace trace(ClientLevel level, BlockPos a, BlockPos b, int left, int right, Direction face, int run) {
        long now = level.getGameTime();
        var old = last;
        if (old != null && now == old.tick() && a.equals(old.a()) && b.equals(old.b())
                && old.left() == left && old.right() == right) return old;
        int base = b.getY() - a.getY();
        int grade = base + right - left;
        RopeSpan line = RopeSpan.fits(run, grade) ? new RopeSpan(run, grade, left, right) : null;
        List<BlockPos> rocks = new ArrayList<>();
        boolean pending = false;
        if (line != null) {
            for (int i = 1; i < run; i++) {
                var column = a.relative(face, i);
                int high = line.ceiling(i);
                for (int y = line.floor(i); y <= high; y++) {
                    var point = column.above(y);
                    if (level.isInWorldBounds(point) && !WorkshopPicking.loaded(level, point)) pending = true;
                    else if (!free(level, point)) rocks.add(point);
                }
            }
        }
        RopeSpan raised = null;
        if (!pending && (line == null || !rocks.isEmpty())) {
            raised = RopeClearance.rig(run, base, left, right, (i, y) ->
                    free(level, a.relative(face, i).above(y))).orElse(null);
        }
        var fresh = new Trace(now, a.immutable(), b.immutable(), left, right, line, raised, List.copyOf(rocks), pending);
        last = fresh;
        return fresh;
    }

    private static boolean free(ClientLevel level, BlockPos pos) {
        return WorkshopPicking.loaded(level, pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getBlockState(pos).isAir();
    }

    private static void survey(ClientLevel level, BlockPos a, BlockPos b) {
        int x = b.getX() - a.getX(), z = b.getZ() - a.getZ();
        int run = Math.abs(x) + Math.abs(z);
        boolean eastWest = Math.abs(x) >= Math.abs(z);
        Direction face = eastWest ? (x >= 0 ? Direction.EAST : Direction.WEST)
                : (z >= 0 ? Direction.SOUTH : Direction.NORTH);
        var end = level.getBlockEntity(b);
        int near = RopeMastBlock.height(level, a);
        int far = end instanceof RopewayStationEntity ? RopeMastBlock.height(level, b) : 0;
        var home = pin(a.above(near));
        var tip = pin(b.above(far));
        if (x != 0 && z != 0) {
            BlockPos foot = eastWest ? b.offset(0,0,-z) : b.offset(-x,0,0);
            var square = pin(foot.above(far));
            Gizmos.line(home, square, 0xAE91B8C7, 1.35F);
            Gizmos.arrow(tip, square, AMBER, 2).setAlwaysOnTop();
            note = new Hint(tip, AMBER, Component.translatable(PREFIX + "align", Math.min(Math.abs(x), Math.abs(z))));
            return;
        }
        boolean actual = end instanceof RopewayStationEntity;
        if (end instanceof RopewayStationEntity terminal && terminal.span() != null
                || !actual && !level.getBlockState(b).canBeReplaced()) {
            mark(b);
            note = new Hint(tip, BLOCKED, Component.translatable(PREFIX + (actual ? "busy" : "blocked")));
            return;
        }
        var preview = trace(level, a, b, near, far, face, run);
        var line = preview.line();
        var raised = preview.raised();
        boolean open = !preview.pending() && preview.rocks().isEmpty();
        if (line != null) ribbons(a, face, line, open, false);
        else Gizmos.line(home, tip, BLOCKED, 1.5F);
        for (var rock : preview.rocks()) mark(rock);
        if (preview.pending()) {
            note = new Hint(tip, AMBER, Component.translatable(PREFIX + "unloaded"));
            return;
        }
        if (raised != null) {
            suggest(a, near, raised.near());
            suggest(b, far, raised.far());
            ribbons(a, face, raised, true, true);
            note = new Hint(tip, JADE, Component.translatable(PREFIX + "raise",
                    raised.near() - near, raised.far() - far));
            return;
        }
        if (line == null) {
            int grade = b.getY() + far - a.getY() - near;
            note = new Hint(tip, BLOCKED, Component.translatable(PREFIX + "reach", Math.abs(grade), run));
            return;
        }
        if (!open) {
            note = new Hint(tip, BLOCKED, Component.translatable(PREFIX + "blocked"));
            return;
        }
        sockets(a, face, true);
        sockets(b, face.getOpposite(), false);
        Gizmos.point(tip, JADE, 6).setAlwaysOnTop();
        note = new Hint(tip, JADE, Component.translatable(PREFIX + (actual ? "hang" : "mark"), run, line.rise(),
                EngineeringUnits.duration(line.strokes() * RopeSpan.PERIOD / 20.0), EngineeringUnits.energy(line.energyJ(16, 16))));
    }

    private static void mark(BlockPos cell) {
        Gizmos.cuboid(new AABB(cell).inflate(.01), GizmoStyle.strokeAndFill(BLOCKED, 1.5F, 0x36E15734))
                .setAlwaysOnTop();
    }

    private static void suggest(BlockPos base, int current, int target) {
        for (int i = current + 1; i <= target; i++)
            Gizmos.cuboid(new AABB(base.above(i)).deflate(.045), GizmoStyle.strokeAndFill(JADE, 1.25F, 0x2563F4C6))
                    .setAlwaysOnTop();
        if (target > current)
            Gizmos.arrow(pin(base.above(current)), pin(base.above(target)), JADE, 2).setAlwaysOnTop();
    }

    /// Twin dotted cables above, solid keel below. The latter follows the
    /// *bottom of the loaded sling*, not a straight chord through both posts.
    private static void ribbons(BlockPos a, Direction face, RopeSpan line, boolean free, boolean remedy) {
        var base = Vec3.atBottomCenterOf(a);
        var cross = face.getClockWise();
        int count = Math.max(8, line.run() * 2);
        int low = remedy ? JADE : free ? 0xFFF1D9A3 : BLOCKED;
        Vec3 previous = base.add(0, line.underside(0), 0);
        int step = Math.max(2, count / 5);
        for (int i = 0; i < count; i++) {
            double x = (double) line.run() * i / count;
            double y = (double) line.run() * (i + 1) / count;
            var edge = base.relative(face, y).add(0, line.underside(y), 0);
            Gizmos.line(previous, edge, low, remedy ? 1.8F : 1.45F).setAlwaysOnTop();
            if (!remedy) {
                double cut = x + .61 * (y - x);
                var from = previous.add(0, RopeSpan.DEPTH, 0);
                var to = base.relative(face, cut).add(0, line.height(cut), 0);
                Gizmos.line(from.relative(cross, .227), to.relative(cross, .227), free ? JADE : BLOCKED, 1.25F);
                Gizmos.line(from.relative(cross, -.227), to.relative(cross, -.227), free ? AMBER : BLOCKED, 1.25F);
                if (i > 0 && i % step == 0) {
                    Gizmos.line(from, previous, 0xAAB0BDC7, 1);
                    Gizmos.line(previous.relative(cross,-.41), previous.relative(cross,.41),low,1.5F);
                }
            }
            previous = edge;
        }
    }

    private static Vec3 pin(BlockPos pos) {
        return Vec3.atBottomCenterOf(pos).add(0,RopeSpan.EYE,0);
    }

    private static void sockets(BlockPos pos, Direction face, boolean powered) {
        var centre = Vec3.atCenterOf(pos);
        Gizmos.arrow(centre.relative(face, -1.06), centre.relative(face, -.38), AMBER, 2).setAlwaysOnTop();
        Gizmos.arrow(centre.add(0, -.31, 0), centre.add(0, -.98, 0), JADE, 2).setAlwaysOnTop();
        if (powered) Gizmos.point(centre.add(0, .55, 0), 0xFF8DE1FE, 5.75F).setAlwaysOnTop();
    }

    @SubscribeEvent public static void label(RenderHudEvent.Post event) {
        if (note == null) return;
        var g = event.getGuiGraphics();
        var view = PlantProjection.current(g);
        if (!CameraController.controlsActive()) {
            FactoryLabels.submit(g, g.guiWidth() / 2, g.guiHeight() / 2 + 14, note.ink(), note.text(), 31);
            return;
        }
        if (view == null) return;
        var point = view.project(note.spot());
        if (point != null) FactoryLabels.submit(g, point.x(), point.y(), note.ink(), note.text(), 31);
    }
}
