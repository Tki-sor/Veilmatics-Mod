package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/// A tee has one visible join, not one slightly different ray per incident pipe.
/// Vertex indices are stable within one observation, never across rebuilt routes.
/// Keep the camera and the level out of this cache: the latter is not ours to retain.
final class ProbeProjection {
    private static final PlantProjection.Point OUT = new PlantProjection.Point(0, 0, 0);
    private final PlantProjection.Point[] projected = new PlantProjection.Point[2 * CircuitTrace.LIMIT];
    private final byte[] visibility = new byte[projected.length];
    private final double height;
    private final Ray ray;
    private Vec3 eye = Vec3.ZERO;
    private int ceiling;
    private long checked;
    private boolean changed = true;

    @FunctionalInterface
    interface Ray {
        boolean reaches(ClientLevel level, Vec3 eye, BlockPos position);
    }

    ProbeProjection(double height, Ray ray) {
        this.height = height;
        this.ray = ray;
    }

    void invalidate() {
        changed = true;
    }

    /// A change in zoom, rotation or viewport always gets a fresh projection.
    /// Only occlusion may be reused, never past a layer change or route rebuild.
    boolean begin(PlantProjection view, int top, long tick, int vertices) {
        Arrays.fill(projected, 0, vertices, null);
        if (!changed && top == ceiling && tick >= checked && tick - checked < 5
                && eye.distanceToSqr(view.eye()) <= .12) return false;
        checked = tick;
        ceiling = top;
        eye = view.eye();
        changed = false;
        Arrays.fill(visibility, 0, vertices, (byte) 0);
        return true;
    }

    PlantProjection.@Nullable Point screen(PlantProjection view, int node, BlockPos pos) {
        return screen(view, node, pos, null);
    }

    PlantProjection.@Nullable Point screen(PlantProjection view, int node, BlockPos pos, @Nullable Vec3 anchor) {
        var point = projected[node];
        if (point == null) {
            point = anchor == null ? view.project(pos.getX() + .5, pos.getY() + height, pos.getZ() + .5)
                    : view.project(pos.getX() + anchor.x, pos.getY() + anchor.y, pos.getZ() + anchor.z);
            projected[node] = point == null ? OUT : point;
        }
        return point == OUT ? null : point;
    }

    /// Test only after clipping. A point that was off-screen during the last
    /// refresh still gets its first line-of-sight check as soon as it appears.
    boolean visible(ClientLevel level, int node, BlockPos pos) {
        if (visibility[node] == 0)
            visibility[node] = (byte) (ray.reaches(level, eye, pos) ? 1 : -1);
        return visibility[node] > 0;
    }
}
