package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.PipeProfile.*;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/// Validate geometry before it becomes atlas quads: no hidden per-block end walls,
/// duplicate surfaces or twisted mitres under any rotation of a six-way joint.
public final class PipeShellTest {
    private final Set<Set<Vec3>> seen = new HashSet<>();
    private final int[] edges = new int[6];
    private int panes;
    private static int checked;

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private void face(PipeShell.Finish paint, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        var vertices = Set.of(a,b,c,d);
        require(seen.add(vertices), "Duplicate surface: " + paint);
        for (var v : vertices)
            require(Math.abs(v.x) <= 8 && Math.abs(v.y) <= 8 && Math.abs(v.z) <= 8, "Outside block");
        var normal = b.subtract(a).cross(c.subtract(a));
        require(normal.lengthSqr() > 1e-8, "Zero area");
        require(normal.dot(c.subtract(a).cross(d.subtract(a))) > 0, "Folded corner");
        require(Math.abs(normal.dot(d.subtract(a))) < 1e-6, "Twisted face");
        for (var dir : FACES) {
            int end = 0;
            for (var v : vertices) if (v.dot(vector(dir)) == 8) end++;
            require(end <= 2, "Solid wall at a connection");
            if (end == 2) edges[dir.ordinal()]++;
        }
        if (paint.translucent) panes++;
        checked++;
    }

    private void checkBody(int mask) {
        new PipeShell(this::face).body(mask);
        for (var side : FACES) {
            boolean open = (mask & bit(side)) != 0;
            require(edges[side.ordinal()] == (open ? 36 : 0), "Broken profile: " + mask + " " + side);
        }
        if (Integer.bitCount(mask) == 2) {
            int sections = bend(mask) == null ? 1 : 3;
            require(seen.size() == 36 * sections && panes == 12 * sections, "Broken sleeve");
        } else if (Integer.bitCount(mask) >= 3) {
            require(panes >= 6, "Blind junction");
        }
    }

    public static void main(String[] args) {
        require(WINDOW / CASE >= .70 && WINDOW / CASE <= .80 && WINDOW > 1.5 && CASE < RAIL, "Sight width");
        MitredBoreTest.run();
        GlassDisconnectTest.run();
        ReserveWindowTest.run();
        StandingColumnTest.run();
        var grate = new PipeShellTest();
        new PipeShell(grate::face).grate();
        for (var quad : grate.seen) for (var point : quad) {
            require(point.y > 6 && point.y < 8, "Grate clips the elbow or deck");
            require(Math.max(Math.abs(point.x),Math.abs(point.z)) >= RAIL, "Grate clips the glass");
        }
        int turns = 0;
        for (int mask = 0; mask <= ALL; mask++) {
            new PipeShellTest().checkBody(mask);
            if (bend(mask) != null) turns++;
        }
        require(turns == 12, "Every horizontal and vertical bend");
        for (var dir : FACES) {
            var socket = new PipeShellTest();
            new PipeShell(socket::face).reservoir(dir);
            require(socket.edges[dir.ordinal()] == (dir == Direction.DOWN ? 0 : 8),
                    "Reservoir face must mate to the octagonal pipe shoe");
            var gland = new PipeShellTest();
            new PipeShell(gland::face).gland(dir);
            require(gland.edges[dir.ordinal()] == 8, "Machine sleeve missing");
            if (positive(dir) == dir) {
                var clamp = new PipeShellTest();
                new PipeShell(clamp::face).clamp(dir);
                for (var side : FACES) {
                    if (side.getAxis() == dir.getAxis()) continue;
                    double reach = clamp.seen.stream().flatMap(Set::stream)
                            .mapToDouble(v -> v.dot(vector(side))).max().orElseThrow();
                    require(reach == 3, "Clamp must reach the supporting cradle exactly");
                }
                new PipeShell(new PipeShellTest()::face).glint(dir,false);
                new PipeShell(new PipeShellTest()::face).glint(dir,true);
            }
        }
        System.out.println("64 masks, 12 mitred bends, 6 glands, 3 clamp axes: " + checked + " faces checked");
    }
}
