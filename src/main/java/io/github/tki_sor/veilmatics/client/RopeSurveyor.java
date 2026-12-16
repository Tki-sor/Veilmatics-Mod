package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RopeSurvey;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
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
                || !mc.gameRenderer.gameRenderState().shouldRenderLevel
                || !CameraController.controlsActive() || !CameraController.projectionReady()) return;
        var cursor = WorkshopPicking.target();
        var held = mc.player.getMainHandItem();
        if (start == null) {
            if (cursor == null || !WorkshopPicking.loaded(level, cursor)
                    || cursor.getY() > WorkshopCutaway.ceiling()
                    || !level.getBlockState(cursor).is(ContentRegistry.ROPEWAY_STATION.get())) return;
            if ((held.is(ContentRegistry.POWER_PROBE.get()) || CameraController.planning())
                    && level.getBlockEntity(cursor) instanceof RopewayStationEntity post && post.span() != null) {
                if (held.is(ContentRegistry.POWER_PROBE.get())) {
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
        var pivot = pin(start);
        Gizmos.point(pivot, AMBER, 7).setAlwaysOnTop();
        // Prefer the actual single-cell blueprint over the block it rests on.
        var plan = WorkshopPlan.preview();
        boolean placing = plan.size() == 1 && plan.getFirst().state().is(ContentRegistry.ROPEWAY_STATION.get());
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

    private static void survey(ClientLevel level, BlockPos a, BlockPos b) {
        int x = b.getX() - a.getX(), z = b.getZ() - a.getZ(), h = b.getY() - a.getY();
        int run = Math.abs(x) + Math.abs(z);
        boolean eastWest = Math.abs(x) >= Math.abs(z);
        Direction face = eastWest ? (x >= 0 ? Direction.EAST : Direction.WEST)
                : (z >= 0 ? Direction.SOUTH : Direction.NORTH);
        var tip = pin(b);
        if (x != 0 && z != 0) {
            BlockPos foot = eastWest ? b.offset(0,0,-z) : b.offset(-x,0,0);
            Gizmos.line(pin(a), pin(foot), 0xAE91B8C7, 1.35F);
            Gizmos.arrow(tip, pin(foot), AMBER, 2).setAlwaysOnTop();
            note = new Hint(tip, AMBER, Component.translatable(PREFIX + "align", Math.min(Math.abs(x), Math.abs(z))));
            return;
        }
        if (!RopeSpan.fits(run, h)) {
            Gizmos.line(pin(a), tip, BLOCKED, 1.5F);
            note = new Hint(tip, BLOCKED, Component.translatable(PREFIX + "reach", Math.abs(h), run));
            return;
        }

        var span = new RopeSpan(run, h);
        BlockPos stop = obstruction(level, a, face, span);
        boolean actual = level.getBlockEntity(b) instanceof RopewayStationEntity terminal && terminal.span() == null;
        if (!actual && !level.getBlockState(b).canBeReplaced()) stop = b;
        int ink = stop == null ? JADE : BLOCKED;
        for (int i = 0; i < run * 2; i++) {
            double left = i * .5;
            double right = left + .32;
            Vec3 from = pin(a).relative(face, left).add(0, span.height(left)-RopeSpan.EYE, 0);
            Vec3 to = pin(a).relative(face, right).add(0, span.height(right)-RopeSpan.EYE, 0);
            var offset = face.getClockWise();
            Gizmos.line(from.relative(offset, .227), to.relative(offset, .227), ink, 1.5F);
            Gizmos.line(from.relative(offset, -.227), to.relative(offset, -.227), stop == null ? AMBER : ink, 1.5F);
        }
        if (stop != null) {
            Gizmos.cuboid(new AABB(stop).inflate(.01), GizmoStyle.strokeAndFill(BLOCKED, 1.5F, 0x36E15734))
                    .setAlwaysOnTop();
            note = new Hint(Vec3.atCenterOf(stop), BLOCKED, Component.translatable(PREFIX + "blocked"));
            return;
        }
        sockets(a, face, true);
        sockets(b, face.getOpposite(), false);
        Gizmos.point(tip, ink, 6).setAlwaysOnTop();
        note = new Hint(tip, ink, Component.translatable(PREFIX + (actual ? "hang" : "mark"), run, h,
                span.strokes() * RopeSpan.PERIOD / 20.0, span.energyJ(16, 16)));
    }

    private static @Nullable BlockPos obstruction(ClientLevel level, BlockPos origin, Direction face, RopeSpan span) {
        for (int x = 1; x < span.run(); x++) {
            BlockPos column = origin.relative(face, x);
            int high = span.ceiling(x);
            for (int i = span.floor(x); i <= high; i++) {
                var pos = column.above(i);
                if (!WorkshopPicking.loaded(level, pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || !level.isEmptyBlock(pos)) return pos;
            }
        }
        return null;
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
        if (view == null) return;
        var point = view.project(note.spot());
        if (point != null) FactoryLabels.submit(g, point.x(), point.y(), note.ink(), note.text(), 31);
    }
}
