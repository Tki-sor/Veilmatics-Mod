package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopOverlay.part;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ModuleNet.Ink;
import io.github.tki_sor.veilmatics.server.PenstockBlock;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.RainCrownBlock;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.RiserGlassBlock;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.server.WeirBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// Draw the empty hardware. Neither a cut pipe nor a tank is evidence of flow.
/// Sleeves stop just inside the cell; the survey marks outside show actual joins.
final class HydroGhost {
    private static final Direction[] SIDES = Direction.values();
    private static final Direction NORTH = Direction.NORTH;
    static final int NEW_PART = -1;

    private HydroGhost() {}

    static boolean shows(BlockState state) {
        var b = state.getBlock();
        return b instanceof SurgeTankBlock || b instanceof RiserGlassBlock || b instanceof RainCrownBlock
                || b instanceof PenstockBlock || b instanceof ShuttleValveBlock
                || b instanceof RiverPumpBlock || b instanceof RelayPumpBlock || b instanceof WeirBlock;
    }

    /// Site quotes omit the layout. Read the same matched source cell as the
    /// outlet arrows, not a newly rotated default or a nearby live machine.
    static int fittings(Ink source, Rotation turn) {
        var block = source.shape().getBlock();
        if (source.layout() != 0 && (block instanceof SurgeTankBlock || block instanceof RelayPumpBlock
                || block instanceof WeirBlock || block instanceof RiverPumpBlock)) {
            var intake = block instanceof RiverPumpBlock ? Role.MEDIUM : Role.WATER;
            for (var side : SIDES)
                if ((source.rolesOn(side,turn) & (1 << intake.ordinal())) != 0) return bit(side);
        }
        return 0;
    }

    /// Keep output arrows independent of the direction of the mounting feet.
    static int draw(Vec3 c, BlockState state, GizmoStyle ink, int outlets, int water) {
        var b = state.getBlock();
        var front = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, NORTH);
        boolean near = Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(c) < 28 * 28;
        int rgb = ink.stroke() & 0xffffff;
        var glass = GizmoStyle.strokeAndFill(0xad000000 | rgb, 1f, 0x13000000 | rgb);
        if (water == NEW_PART) {
            water = outlets = 0;
            var type = PortStencil.of(state);
            if (type == PortStencil.TANK || type == PortStencil.RELAY || type == PortStencil.WEIR)
                water = bit(type.standard(Role.WATER,front));
            if (type == PortStencil.PUMP) water = bit(type.standard(Role.MEDIUM,front));
            if (type == PortStencil.PUMP || type == PortStencil.RELAY || type == PortStencil.WEIR)
                outlets = bit(type.standard(Role.PRODUCT,front));
            if (type == PortStencil.WEIR) outlets |= bit(type.standard(Role.BYPRODUCT,front));
        } else if (outlets < 0) {
            // Never invent a direction for an unmatched sheet entry.
            outlets = 0;
        }

        if (b instanceof SurgeTankBlock) tank(c, ink, glass, near);
        else if (b instanceof RiserGlassBlock) riser(c, ink, glass, near);
        else if (b instanceof RainCrownBlock) crown(c, ink, glass, state, near);
        else if (b instanceof PenstockBlock) penstock(c, ink, glass, state);
        else if (b instanceof ShuttleValveBlock) {
            part(c,NORTH,glass,3,3,3,13,13,13);
            int arms = ShuttleValveBlock.sockets(state);
            for (var side : SIDES) if ((arms & bit(side)) != 0) {
                boolean common = side == state.getValue(ShuttleValveBlock.COMMON);
                collar(c,side,ink,4.9,7.97,common ? 3.48 : 2.7);
                if (common && near) collar(c,side,ink,6.7,7.26,3.95);
            }
            return 0;
        } else if (b instanceof WeirBlock) {
            part(c,front,ink,1,0,1.4,15,4.2,14.4);
            part(c,front,glass,2,4.2,10,14,11.25,14);
            part(c,front,ink,5.2,7.45,5.55,10.8,14.75,12.45);
            if (near) part(c,front,glass,2.2,4.2,2,13.8,6.2,9.75);
        } else pump(c,front,ink,glass,b instanceof RelayPumpBlock,near);

        int faces = water | outlets;
        if (faces != 0) for (var side : SIDES) if ((faces & bit(side)) != 0) {
            if (b instanceof RiverPumpBlock && (water & bit(side)) != 0) {
                // River intakes are grilles against a world source, not pipe sockets.
                collar(c,side,ink,7.1,7.96,3.52);
                if (near) {
                    var across = side.getAxis().isHorizontal() ? side.getClockWise() : Direction.EAST;
                    var middle = c.relative(side,.499);
                    Gizmos.line(middle.relative(across,-.205),middle.relative(across,.205),ink.stroke(),1.35f)
                            .setAlwaysOnTop();
                }
                continue;
            }
            collar(c,side,ink,5.94,7.95,3.08);
            if (near) collar(c,side,glass,7.18,7.85,3.62);
        }
        return outlets;
    }

    private static int bit(Direction side) { return 1 << side.ordinal(); }

    static void collar(Vec3 c, Direction side, GizmoStyle ink, double start, double end, double radius) {
        double r = radius / 16;
        var sleeve = new AABB(c.relative(side,start/16),c.relative(side,end/16))
                .inflate(side.getStepX() == 0 ? r : 0, side.getStepY() == 0 ? r : 0, side.getStepZ() == 0 ? r : 0);
        Gizmos.cuboid(sleeve,ink).setAlwaysOnTop();
    }

    private static void tank(Vec3 c, GizmoStyle ink, GizmoStyle glass, boolean near) {
        part(c,NORTH,ink,1,0,1,15,2,15);
        part(c,NORTH,glass,2,2,2,14,14,14);
        if (near) {
            for (int x = 1; x <= 13; x += 12) {
                part(c,NORTH,ink,x,2,1,x+2,14,3);
                part(c,NORTH,ink,x,2,13,x+2,14,15);
                part(c,NORTH,ink,x,14,3,x+2,15.9,13);
            }
            part(c,NORTH,ink,1,14,1,15,15.9,3);
            part(c,NORTH,ink,1,14,13,15,15.9,15);
        } else part(c,NORTH,ink,1,14,1,15,15.9,15);
    }

    private static void riser(Vec3 c, GizmoStyle ink, GizmoStyle glass, boolean near) {
        // An open course of the tower, not a second full square reservoir.
        Gizmos.circle(c.add(0,-7.0/16,0), .369f, CircleGizmo.Plane.XZ, ink).setAlwaysOnTop();
        Gizmos.circle(c.add(0, 7.0/16,0), .369f, CircleGizmo.Plane.XZ, ink).setAlwaysOnTop();
        for (var side : Direction.Plane.HORIZONTAL) {
            var rim = c.relative(side,5.06/16);
            if (near) {
                var edge = side.getClockWise();
                var a = rim.relative(edge,-2.08/16);
                var b = rim.relative(edge, 2.08/16);
                Gizmos.rect(a.add(0,-.43,0),b.add(0,-.43,0),b.add(0,.43,0),a.add(0,.43,0),glass)
                        .setAlwaysOnTop();
            } else Gizmos.line(rim.add(0,-.43,0),rim.add(0,.43,0),glass.stroke(),1).setAlwaysOnTop();
        }
    }

    private static void crown(Vec3 c, GizmoStyle ink, GizmoStyle glass, BlockState state, boolean near) {
        part(c,NORTH,ink,3.2,0,3.2,12.8,2.8,12.8);
        part(c,NORTH,glass,.05,2.8,.05,15.95,3.56,15.95);
        part(c,NORTH,ink,.06,3.54,5.84,15.94,4.18,10.16);
        part(c,NORTH,ink,5.79,3.47,.06,10.21,4.29,15.94);
        if (near) for (int x = 0; x <= 14; x += 14)
            for (int z = 0; z <= 14; z += 14)
                part(c,NORTH,glass,x+.3,3.56,z+.3,x+1.7,7.16,z+1.7);
        if (state.getValue(RainCrownBlock.PHASE) == RainCrownBlock.Phase.SHUT)
            part(c,NORTH,ink,4.5,4.3,4.5,11.5,5,11.5);
    }

    private static void penstock(Vec3 c, GizmoStyle ink, GizmoStyle glass, BlockState state) {
        part(c,NORTH,glass,4.85,0,4.85,11.15,16,11.15);
        collar(c,Direction.UP,ink,6.9,8,3.3);
        collar(c,Direction.DOWN,ink,6.9,8,3.3);
        if (state.getValue(PenstockBlock.SHUT)) part(c,NORTH,ink,4.4,7.2,4.4,11.6,8.8,11.6);
        int arms = ConnectedPipeModel.ports(state);
        for (var side : Direction.Plane.HORIZONTAL)
            if ((arms & bit(side)) != 0) collar(c,side,ink,3.1,7.97,3.55);
    }

    private static void pump(Vec3 c, Direction face, GizmoStyle ink, GizmoStyle glass, boolean relay, boolean near) {
        part(c,face,ink,.8,0,1,15.2,3,15);
        if (relay) {
            part(c,face,glass,1.2,3,1.9,14.8,8.8,14.2);
            gear(c,face,ink,RelayWorks.LEFT,near);
            gear(c,face,ink,RelayWorks.RIGHT,near);
        } else {
            var axle = c.relative(face.getClockWise(),(PumpJack.X-8)/16.0).relative(face,-1.0/16)
                    .add(0,(PumpJack.Y-8)/16.0,0);
            var plane = face.getAxis() == Direction.Axis.Z ? CircleGizmo.Plane.XY : CircleGizmo.Plane.YZ;
            Gizmos.circle(axle, PumpJack.RAD/16, plane, ink).setAlwaysOnTop();
            part(c,face,ink,10.3,3,6,13.9,11.65,10);
            if (near) {
                part(c,face,glass,3.4,3,10.6,7,11.9,13.4);
                part(c,face,ink,2.5,9,4.45,12.72,11.3,5.46);
            }
        }
    }

    private static void gear(Vec3 c, Direction face, GizmoStyle ink, double x, boolean near) {
        var hub = c.relative(face.getClockWise(),(x-8)/16).add(0,(RelayWorks.FACE-8)/16,0);
        Gizmos.circle(hub, RelayWorks.TIP/16, CircleGizmo.Plane.XZ, ink).setAlwaysOnTop();
        if (near) part(c,face,ink,x-.9,8.8,7.1,x+.9,11.95,8.9);
    }
}
