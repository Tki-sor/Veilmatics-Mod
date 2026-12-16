package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.EqualizerRoute;
import io.github.tki_sor.veilmatics.server.EqualizingValveBlock;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// An installation straightedge, not a simulated water pulse. Brackets mark
/// the two seats. A short cross marks a break or an existing second tap.
/// Never lifts a depth-tested mark through a floor or a cutaway layer.
final class EqualizerGuide {
    private static final int BRASS = 0xffffc16a, MINT = 0xff82eedb, RED = 0xffff765f, ASH = 0xffa7b9c5;
    private static @Nullable Component label;

    private EqualizerGuide() {}

    static void begin() { label = null; }
    static @Nullable Component hint() { return label; }

    static void draft(WorkshopPlan.Cell cell) {
        if (!(cell.state().getBlock() instanceof EqualizingValveBlock)
                || cell.status() != WorkshopPlan.Status.READY) return;
        var route = mark(cell.pos(), cell.state());
        if (route == null) return;
        String id = !route.joined() ? route.fault().name().toLowerCase(Locale.ROOT)
                : route.drop() == 0 ? "side" : "base";
        label = Component.translatable("plan.veilmatics.equalizing_valve." + id, route.span(), route.drop())
                .withColor((route.joined() ? MINT : BRASS) & 0xffffff);
    }

    static void inspect(BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof EqualizingValveBlock)) return;
        var player = Minecraft.getInstance().player;
        if (player != null && player.isHolding(ContentRegistry.POWER_PROBE.get())) mark(pos, state);
    }

    private static @Nullable EqualizerRoute mark(BlockPos pos, BlockState state) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        var route = EqualizerRoute.survey(level, pos, state.getValue(EqualizingValveBlock.FACING));
        // Do not indicate the presence or direction of an absent chunk.
        if (route.fault() == EqualizerRoute.Fault.UNLOADED) return route;
        int cut = CameraController.planning() ? CameraController.layer() : Integer.MAX_VALUE;
        if (route.pipe().getY() > cut) return route;
        var origin = Vec3.atBottomCenterOf(route.pipe()).add(0, .79, 0);
        if (route.along() != null) {
            branch(route, route.first(), origin, cut);
            branch(route, route.second(), origin, cut);
        } else cross(origin, RED);
        if (route.fault() == EqualizerRoute.Fault.DUPLICATE && route.obstruction() != null
                && route.obstruction().getY() <= cut)
            cross(Vec3.atBottomCenterOf(route.obstruction()).add(0, .85, 0), RED);
        return route;
    }

    private static void branch(EqualizerRoute route, EqualizerRoute.End end, Vec3 root, int cut) {
        var target = end.pos();
        int delta = target.getY() - route.pipe().getY();
        int color = end.found() ? route.joined() ? MINT : BRASS : ASH;
        var bend = new Vec3(target.getX() + .5, root.y, target.getZ() + .5);
        var d = bend.subtract(root).normalize();
        var left = new Vec3(-d.z, 0, d.x);
        var stop = bend.subtract(d.scale(delta == 0 && end.found() ? .51 : .05));
        stroke(root, stop, color);
        // Short crossbars are a length scale. They are deliberately not
        // arrows: the next transfer can go either way or remain at rest.
        for (int i = 1; i < (int) Math.round(root.distanceTo(bend)); i++) {
            var notch = root.add(d.scale(i));
            stroke(notch.subtract(left.scale(.09)), notch.add(left.scale(.09)), BRASS);
        }
        boolean hidden = target.getY() > cut;
        if (delta > 0) {
            double top = hidden ? cut + .95 : target.getY() + (end.found() ? -.02 : .74);
            // Offset upstands to sit on the pipe rather than in its center.
            var side = bend.subtract(d.scale(.23));
            stroke(side, new Vec3(side.x, top, side.z), color);
            stop = new Vec3(side.x, top, side.z);
        }
        if (!end.found() && !hidden) cross(stop, RED);
        else {
            int cap = hidden ? BRASS : color;
            var l = stop.add(left.scale(.28));
            var r = stop.subtract(left.scale(.28));
            stroke(l, r, cap);
            stroke(l, l.subtract(d.scale(.13)), cap);
            stroke(r, r.subtract(d.scale(.13)), cap);
        }
    }

    private static void cross(Vec3 at, int color) {
        stroke(at.add(-.19, 0, -.19), at.add(.19, 0, .19), color);
        stroke(at.add(-.19, 0, .19), at.add(.19, 0, -.19), color);
    }

    private static void stroke(Vec3 a, Vec3 b, int color) {
        Gizmos.line(a, b, 0xe5172832, 4.7f);
        Gizmos.line(a, b, color, 2.1f);
    }
}
