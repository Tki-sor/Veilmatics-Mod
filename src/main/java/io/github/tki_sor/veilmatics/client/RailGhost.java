package io.github.tki_sor.veilmatics.client;

import net.minecraft.core.Direction;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

/// A paired line on the ballast, not an arrow floating above every sleeper.
/// Bake ten profiles once. The two rails end at matching tangents and heights.
final class RailGhost {
    private static final Direction N = Direction.NORTH, E = Direction.EAST, S = Direction.SOUTH, W = Direction.WEST;
    private record Station(Vec3 left, Vec3 right, Vec3 base) {}
    private static final Station[][] LINES = new Station[RailShape.values().length][];
    static {
        for (var shape : RailShape.values()) LINES[shape.ordinal()] = switch (shape) {
            case NORTH_SOUTH -> line(N, S, false);
            case EAST_WEST -> line(W, E, false);
            case ASCENDING_EAST -> line(W, E, true);
            case ASCENDING_WEST -> line(E, W, true);
            case ASCENDING_NORTH -> line(S, N, true);
            case ASCENDING_SOUTH -> line(N, S, true);
            case NORTH_WEST -> line(N, W, false);
            case SOUTH_WEST -> line(S, W, false);
            case NORTH_EAST -> line(N, E, false);
            case SOUTH_EAST -> line(S, E, false);
        };
    }

    private RailGhost() {}

    private static Station[] line(Direction entry, Direction exit, boolean rise) {
        var a = Vec3.ZERO.relative(entry, .5);
        var b = Vec3.ZERO.relative(exit, .5);
        var steps = new Station[entry.getAxis() == exit.getAxis() ? 3 : 5];
        for (int i = 0; i < steps.length; i++) {
            double t = (double) i / (steps.length - 1);
            var centre = a.scale((1 - t) * (1 - t)).add(b.scale(t * t)).add(0, .09 + (rise ? t : 0), 0);
            var tangent = b.scale(t).subtract(a.scale(1 - t)).normalize();
            var cross = new Vec3(-tangent.z * .264, 0, tangent.x * .264);
            steps[i] = new Station(centre.subtract(cross), centre.add(cross), centre);
        }
        return steps;
    }

    static void draw(WorkshopPlan.Cell cell, int rgb, boolean endpoint) {
        var state = cell.state();
        var path = LINES[RailSketch.shape(state).ordinal()];
        var root = Vec3.atBottomCenterOf(cell.pos());
        boolean existing = cell.status() == WorkshopPlan.Status.BUILT;
        int colour = (existing ? 0xb4000000 : 0xf1000000) | rgb;
        int bed = state.is(Blocks.DETECTOR_RAIL) ? 0xffe17e56
                : state.is(Blocks.POWERED_RAIL) ? 0xffffcf6a : 0xc1668895;
        for (int i = 0; i < path.length; i++) {
            var at = path[i];
            var l = root.add(at.left);
            var r = root.add(at.right);
            if (!existing && (path.length == 3 || i % 2 == 0)) {
                var extra = r.subtract(l).scale(.19);
                Gizmos.line(l.subtract(extra), r.add(extra), bed, 3).setAlwaysOnTop();
            }
            if (i != 0) {
                var prev = path[i - 1];
                Gizmos.line(root.add(prev.left), l, colour, existing ? 1.25f : 2.5f).setAlwaysOnTop();
                Gizmos.line(root.add(prev.right), r, colour, existing ? 1.25f : 2.5f).setAlwaysOnTop();
            }
        }
        if (endpoint || cell.status() == WorkshopPlan.Status.BLOCKED || state.is(Blocks.DETECTOR_RAIL)) {
            var node = root.add(path[path.length / 2].base);
            Gizmos.point(node, 0xff10232a, 9f).setAlwaysOnTop();
            Gizmos.point(node, state.is(Blocks.DETECTOR_RAIL) && existing ? bed : colour, 5.5f).setAlwaysOnTop();
        }
    }
}
