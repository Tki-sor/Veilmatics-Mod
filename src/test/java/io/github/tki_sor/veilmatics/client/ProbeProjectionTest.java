package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.TransferPath;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/// Compare every projected join with the uncached camera. Exercise two camera
/// heights, fresh views during one game tick and re-used indices after rewiring.
public final class ProbeProjectionTest {
    private static final int COLS = 17, ROWS = 12;

    private ProbeProjectionTest() {}

    public static void main(String[] args) {
        for (double height : new double[]{.62, .64}) {
            grid(height);
            clipping(height);
        }
        System.out.println("ProbeProjectionTest OK: 384 edges, 204 joints, water + electricity");
    }

    private static void grid(double height) {
        var path = new TransferPath();
        var points = new BlockPos[COLS * ROWS];
        for (int i = 0; i < points.length; i++) {
            points[i] = new BlockPos(i % COLS - 8, 3, i / COLS - 6);
            if (i >= COLS) path.add(points[i - COLS].asLong(), points[i].asLong());
            if (i % COLS > 0) path.add(points[i - 1].asLong(), points[i].asLong());
        }
        while (path.size() < CircuitTrace.LIMIT) path.add(points[0].asLong(), points[1].asLong());
        check(path.vertices() == points.length);
        var positions = new BlockPos[path.vertices()];
        for (var point : points) positions[path.vertex(point.asLong())] = point;
        int[] rays = {0};
        var cache = new ProbeProjection(height, (unused, eye, pos) -> {
            rays[0]++;
            return pos.getX() != 0;
        });
        for (int frame = 0; frame < 40; frame++) {
            int now = frame / 4;
            var view = new PlantProjection(367 + frame, 218, Vec3.ZERO,
                    new Matrix4f().scaling(.068f).rotateY(frame * .03125f));
            boolean refreshed = cache.begin(view, 10, now, path.vertices());
            check(refreshed == (frame == 0 || frame == 20));
            var once = new PlantProjection.Point[path.vertices()];
            for (int i = 0; i < path.size(); i++) {
                int a = path.source(i), b = path.sink(i);
                check(positions[a].distManhattan(positions[b]) == 1);
                for (int n : new int[]{a, b}) {
                    var pos = positions[n];
                    var baseline = view.project(pos.getX() + .5, pos.getY() + height, pos.getZ() + .5);
                    var screen = cache.screen(view, n, pos);
                    check(baseline != null && baseline.equals(screen));
                    if (once[n] != null) check(once[n] == screen);
                    once[n] = screen;
                    check(cache.visible(null, n, pos) == (pos.getX() != 0));
                }
            }
            check(rays[0] == points.length * (now < 5 ? 1 : 2));
        }
    }

    private static void clipping(double height) {
        var far = new BlockPos(12, 0, 0);
        var narrow = new PlantProjection(300, 200, Vec3.ZERO, new Matrix4f());
        var wide = new PlantProjection(300, 200, Vec3.ZERO, new Matrix4f().scaling(.05f));
        int[] calls = {0};
        var cache = new ProbeProjection(height, (unused, eye, pos) -> ++calls[0] % 2 == 1);
        check(cache.begin(narrow, 4, 20L, 1));
        check(cache.screen(narrow, 0, far) == null);
        check(cache.screen(narrow, 0, far) == null);
        check(!cache.begin(wide, 4, 20L, 1));
        check(cache.screen(wide, 0, far) != null && cache.visible(null, 0, far));
        check(cache.begin(wide, 5, 20L, 1));
        check(!cache.visible(null, 0, far));
        var moved = new PlantProjection(300, 200, new Vec3(1, 0, 0), new Matrix4f().scaling(.05f));
        check(cache.begin(moved, 5, 21L, 1));
        check(cache.visible(null, 0, far));
        check(cache.begin(moved, 5, 7L, 1));
        check(!cache.visible(null, 0, far));
        cache.invalidate();
        check(cache.begin(moved, 5, 7L, 1));
        check(cache.visible(null, 0, BlockPos.ZERO));
        check(calls[0] == 5);
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("probe joint projection");
    }
}
