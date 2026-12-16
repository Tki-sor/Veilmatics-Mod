package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopOverlay.part;

import io.github.tki_sor.veilmatics.server.GalleryStepsBlock;
import io.github.tki_sor.veilmatics.server.GalleryTrussBlock;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// Keep the openings visible: a complete collision plate is not a solid floor.
/// The upper metal comes from the same surveyed patches as the landing shadow.
final class GalleryGhost {
    private GalleryGhost() {}

    static void floor(BlockPos pos, BlockState state, GizmoStyle ink) {
        var sheets = GallerySheet.forState(state);
        if (sheets == null) return;
        var center = Vec3.atCenterOf(pos);
        boolean deck = state.getBlock() instanceof ServiceDeckBlock;
        boolean near = close(center);
        // Single-width strokes on the short ribs avoid eight brilliant seams
        // at a distance. Keep both separate tread heights even in overview.
        var rib = GizmoStyle.strokeAndFill((ink.stroke() & 0xffffff) | 0x98000000, 1, ink.fill());
        for (int i = 0; i < sheets.length; i++) {
            var q = sheets[i];
            if (!deck || i < 3 && near) {
                var box = new AABB(q.x0(), q.y0(), q.z0(), q.x1(), q.y1(), q.z1());
                Gizmos.cuboid(box.move(pos), i < 2 || !deck ? ink : rib).setAlwaysOnTop();
            } else if (near) {
                var start = Vec3.atLowerCornerOf(pos).add(q.x0(), q.y1(), q.z0());
                double dx = q.x1() - q.x0(), dz = q.z1() - q.z0();
                Gizmos.rect(start, start.add(0,0,dz), start.add(dx,0,dz), start.add(dx,0,0), rib)
                        .setAlwaysOnTop();
            } else {
                if (q.x0() > 0 && q.x1() < 1 && q.z0() > 0 && q.z1() < 1) continue;
                var a = Vec3.atLowerCornerOf(pos).add((q.x0()+q.x1())/2, q.y1(), (q.z0()+q.z1())/2);
                double dx = (q.x1() - q.x0()) / 2, dz = (q.z1() - q.z0()) / 2;
                var v = dx > dz ? new Vec3(dx,0,0) : new Vec3(0,0,dz);
                Gizmos.line(a.subtract(v), a.add(v), ink.stroke(), 1.6f).setAlwaysOnTop();
            }
        }
        if (deck || !near) return;
        var facing = state.getValue(GalleryStepsBlock.FACING);
        for (int side = 0; side < 2; side++) {
            double x = .5 + side * 13;
            // The walkable risers are independent of the two steel stringers.
            part(center, facing, rib, x,6.31,0, x+2,7.69,16);
            part(center, facing, rib, x,12,.125, x+2,14,3.625);
            part(center, facing, rib, x,0,12.375, x+2,6,15.875);
        }
    }

    static void truss(Vec3 center, BlockState state, GizmoStyle ink) {
        var facing = state.getValue(GalleryTrussBlock.AXIS) == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
        part(center, facing, ink, 0,14,4, 16,16,12);
        if (!close(center)) return;
        part(center, facing, ink, 0,8,4.5, 16,9.25,11.5);
        var right = facing.getClockWise();
        // The two 7.5 px braces pivot by ±45° about x=4 and x=12.
        double halfRise = 3.75 / Math.sqrt(2) / 16;
        for (int sign = -1; sign <= 1; sign += 2) {
            var axis = center.relative(facing, sign * 2.5/16).add(0,3.625/16,0);
            for (int end = -1; end <= 1; end += 2) {
                var foot = axis.relative(right, end * (.25 + halfRise)).add(0,-halfRise,0);
                var apex = axis.relative(right, end * (.25 - halfRise)).add(0,halfRise,0);
                Gizmos.line(foot, apex, ink.stroke(), 1.35f).setAlwaysOnTop();
            }
        }
    }

    private static boolean close(Vec3 center) {
        return Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(center) < 28 * 28;
    }
}
