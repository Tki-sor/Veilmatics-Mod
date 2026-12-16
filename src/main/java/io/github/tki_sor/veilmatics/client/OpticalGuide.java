package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MoonPath;
import io.github.tki_sor.veilmatics.server.MoonPostBlock;
import io.github.tki_sor.veilmatics.server.PrismMirrorBlock;
import io.github.tki_sor.veilmatics.server.PrismSelectorBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/// A dry optical sight, not a second transport simulation. A prism being
/// placed doesn't exist yet, so survey its two free faces independently.
final class OpticalGuide {
    private static final int VIOLET = 0xFFD2A1FF;
    private static final int JADE = 0xFF82F5D0;
    private static final int WAIT = 0xFFE5B45E;
    private static final int STOP = 0xFFFF686C;
    private static final int INK = 0xC2152639;

    private OpticalGuide() {}

    static boolean part(BlockState state) {
        return state.getBlock() instanceof MoonPostBlock || state.getBlock() instanceof PrismMirrorBlock;
    }

    static void hover(BlockPos pos, BlockState state) {
        var user = Minecraft.getInstance().player;
        if (user == null) return;
        var hand = user.getMainHandItem();
        if (CameraController.planning() || hand.is(ContentRegistry.POWER_PROBE.get())
                || user.getOffhandItem().is(ContentRegistry.POWER_PROBE.get())
                || hand.is(ContentRegistry.MOON_POST_ITEM.get()) || hand.is(ContentRegistry.PRISM_MIRROR_ITEM.get())
                || hand.is(ContentRegistry.PRISM_SELECTOR_ITEM.get()))
            aim(pos, state);
    }

    static void aim(BlockPos pos, BlockState state) {
        var level = Minecraft.getInstance().level;
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        var pivot = Vec3.atCenterOf(pos);
        if (state.getBlock() instanceof PrismMirrorBlock) {
            var mirror = PrismMirrorBlock.active(state);
            var a = MoonPath.follow(level, pos, mirror.first());
            var b = MoonPath.follow(level, pos, mirror.last());
            boolean complete = a.joinable(b) && a.linked() != b.linked();
            boolean incompatible = a.terminal() && b.terminal() && !complete;
            trace(pivot, a, incompatible);
            trace(pivot, b, incompatible);
            if (state.getBlock() instanceof PrismSelectorBlock) {
                var spare = MoonPath.follow(level, pos, mirror.last().getOpposite());
                trace(pivot, spare, a.terminal() && spare.terminal()
                        && (!a.joinable(spare) || a.linked() == spare.linked()), true);
            }
            point(pivot, complete ? JADE : incompatible ? STOP : WAIT);
            return;
        }
        var face = state.getValue(MoonPostBlock.FACING);
        var path = MoonPath.follow(level, pos, face);
        boolean receiving = state.getValue(MoonPostBlock.RECEIVING);
        boolean match = path.terminal() && receiving != path.linked();
        trace(pivot, path, path.terminal() && !match);
        var bin = pos.relative(face.getOpposite());
        if (bin.getY() > WorkshopCutaway.ceiling()) return;
        var tail = pivot.relative(face, -.74);
        Gizmos.line(tail, pivot, INK, 4).setAlwaysOnTop();
        Gizmos.line(tail, pivot, receiving ? JADE : VIOLET, 2).setAlwaysOnTop();
        point(tail, level.hasChunkAt(bin) && MoonPostBlock.store(level.getBlockState(bin)) ? JADE : WAIT);
    }

    private static void trace(Vec3 start, MoonPath path, boolean conflict) {
        trace(start, path, conflict, false);
    }

    private static void trace(Vec3 start, MoonPath path, boolean conflict, boolean latched) {
        boolean inbound = path.result() == MoonPath.Result.SEND;
        int ink = conflict ? STOP : latched || !path.terminal() ? WAIT : inbound ? VIOLET : JADE;
        var from = start;
        var route = path.flight();
        for (int i = 0; i < route.legs(); i++) {
            Direction face = MoonPath.ray(route, i);
            var end = from.relative(face, route.span(i));
            boolean cut = end.y >= WorkshopCutaway.ceiling() + 1.0;
            if (cut) end = new Vec3(end.x, WorkshopCutaway.ceiling() + .96, end.z);
            if (latched) {
                // An amber dotted sight is a *possible* leg, not a second
                // active delivery. Do not draw a direction of travel on it.
                double distance = from.distanceTo(end);
                for (double offset = .1; offset < distance; offset += .55) {
                    var l = from.relative(face, offset);
                    var r = from.relative(face, Math.min(distance, offset + .28));
                    Gizmos.line(l, r, ink, 1.4F).setAlwaysOnTop();
                }
            } else segment(from, end, face, ink, inbound, path.terminal() && !conflict);
            point(end, cut ? WAIT : ink);
            if (cut) return;
            from = end;
        }
        if (path.terminal()) return;

        var hit = Vec3.atCenterOf(path.stop());
        if (hit.y >= WorkshopCutaway.ceiling() + 1.0) hit = new Vec3(hit.x, WorkshopCutaway.ceiling() + .96, hit.z);
        // Don't draw a guide through the back of a blockage or a hidden layer.
        Direction ray = path.incoming();
        double d = (hit.get(ray.getAxis()) - from.get(ray.getAxis())) * ray.getAxisDirection().getStep();
        if (d <= 0) return;
        var end = from.relative(ray, Math.max(.28, d - .51));
        segment(from, end, ray, WAIT, false, false);
        int color = path.result() == MoonPath.Result.COLD || path.result() == MoonPath.Result.LIMIT ? WAIT : STOP;
        point(end, color);
    }

    private static void segment(Vec3 from, Vec3 to, Direction face, int color, boolean inbound, boolean paired) {
        Gizmos.line(from, to, INK, 3.5F).setAlwaysOnTop();
        Gizmos.line(from, to, color, 1.35F).setAlwaysOnTop();
        if (!paired) return;
        var c = from.lerp(to, .5);
        var d = inbound ? face.getOpposite() : face;
        var across = face.getAxis().isVertical() ? Direction.EAST : face.getClockWise();
        for (int i = -1; i <= 1; i += 2)
            Gizmos.line(c.relative(d, -.10).relative(across, i * .09),
                    c.relative(d, .12), color, 2F).setAlwaysOnTop();
    }

    private static void point(Vec3 at, int color) {
        Gizmos.point(at, INK, 8).setAlwaysOnTop();
        Gizmos.point(at, color, 4.75F).setAlwaysOnTop();
    }
}
