package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// Set-out ribbons, not flow arrows. A route may be built from either end.
/// Use the very same mitres and ramp heights as the glass and fluid meshes.
final class PipeGhost {
    private static final GizmoStyle INACTIVE = GizmoStyle.strokeAndFill(0x885a808c, 1, 0x20546e77);
    private static final Direction[] SIDES = Direction.values();
    private static final GizmoStyle BREAK = GizmoStyle.strokeAndFill(0xffffae54, 2.2f, 0x61dd791f);

    private PipeGhost() {}

    static boolean shows(BlockState state) {
        return state.getBlock() instanceof FluidPipeBlock || state.getBlock() instanceof SaddlePipeBlock;
    }

    static void draw(BlockPos pos, BlockState state, GizmoStyle ink, boolean endpoint, boolean module) {
        Vec3 centre = Vec3.atCenterOf(pos);
        if (state.getBlock() instanceof SaddlePipeBlock) {
            // A live route can favour one axis. A stamp must never borrow a
            // previous B gesture; the quote already contains its rotated joins.
            int joined = SaddlePipeBlock.sockets(state);
            int selected = module ? (endpoint ? 0 : joined) : WorkshopPlan.pipeArms(pos);
            int high = SaddlePipeBlock.upper(state);
            var low = high == SaddlePipeBlock.X ? Direction.SOUTH : Direction.EAST;
            straight(centre, low, selected != 0 && (selected & ~high) == 0 ? INACTIVE : ink);
            var ramp = PipeProfile.arch(high);
            sweep(centre, ramp, selected != 0 && (selected & high) == 0 ? INACTIVE : ink);
            if (joined != 0 && near(centre)) {
                for (var side : SIDES) if ((joined & PipeProfile.bit(side)) != 0)
                    HydroGhost.collar(centre,side,ink,6.82,7.68,2.68);
            }
            if ((selected & high) != 0) centre = centre.add(0, ramp.section(2).centre().y / 16, 0);
        } else {
            int ports = ConnectedPipeModel.ports(state);
            if (!module && pos.equals(WorkshopPlan.pipeReserve().split())) {
                // Mark the first new connection that overloads the circuit.
                // Keep the placement color underneath: the build itself is legal.
                for (var side : SIDES) if ((ports & PipeProfile.bit(side)) != 0)
                    HydroGhost.collar(centre, side, BREAK, 4.6, 6.1, 3.5);
            }
            if (Integer.bitCount(ports) == 1 && near(centre)) {
                var end = SIDES[Integer.numberOfTrailingZeros(ports)];
                HydroGhost.collar(centre,end,ink,6.7,7.7,2.94);
            }
            var bend = PipeProfile.bend(ports);
            if (bend != null) sweep(centre, bend, ink);
            else if (ports == SaddlePipeBlock.X) straight(centre, Direction.EAST, ink);
            else if (ports == SaddlePipeBlock.Z) straight(centre, Direction.SOUTH, ink);
            else if (ports == 3) straight(centre, Direction.UP, ink);
            else {
                var hub = new AABB(centre, centre).inflate(2.25 / 16);
                Gizmos.cuboid(hub, ink).setAlwaysOnTop();
                for (var side : SIDES) if ((ports & PipeProfile.bit(side)) != 0)
                    span(centre, PipeProfile.plane(side, 2.25), PipeProfile.plane(side, 8), ink);
            }
        }
        if (endpoint) {
            Gizmos.point(centre, 0xff0d1a20, 10).setAlwaysOnTop();
            Gizmos.point(centre, ink.stroke(), 6).setAlwaysOnTop();
        }
    }

    private static boolean near(Vec3 c) {
        return Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(c) < 28 * 28;
    }

    private static void straight(Vec3 centre, Direction axis, GizmoStyle style) {
        span(centre, PipeProfile.plane(axis, -8), PipeProfile.plane(axis, 8), style);
    }

    private static void sweep(Vec3 centre, PipeProfile.Sweep path, GizmoStyle ink) {
        for (int i = 0; i < path.pieces(); ++i) span(centre, path.section(i), path.section(i + 1), ink);
    }

    private static void span(Vec3 origin, PipeProfile.Ring from, PipeProfile.Ring to, GizmoStyle ink) {
        // At most two planes on a straight section. One is still visible when looking straight down.
        ribbon(origin, from.centre(), from.u(), to.centre(), to.u(), ink);
        ribbon(origin, from.centre(), from.v(), to.centre(), to.v(), ink);
    }

    private static void ribbon(Vec3 origin, Vec3 start, Vec3 u, Vec3 end, Vec3 v, GizmoStyle ink) {
        var a = origin.add(start.scale(1.0 / 16));
        var b = origin.add(end.scale(1.0 / 16));
        var left = u.scale(2.0 / 16);
        var right = v.scale(2.0 / 16);
        Gizmos.rect(a.subtract(left), a.add(left), b.add(right), b.subtract(right), ink).setAlwaysOnTop();
    }
}
