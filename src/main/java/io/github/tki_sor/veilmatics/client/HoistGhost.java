package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.BridgeCraneBlock;
import io.github.tki_sor.veilmatics.server.CraneIndexerBlock;
import io.github.tki_sor.veilmatics.server.CraneRailBlock;
import io.github.tki_sor.veilmatics.server.CraneStopBlock;
import io.github.tki_sor.veilmatics.server.FreightDispatcherBlock;
import io.github.tki_sor.veilmatics.server.LandingHeadBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderBlock;
import io.github.tki_sor.veilmatics.server.RopeMastBlock;
import io.github.tki_sor.veilmatics.server.RopeTurnBlock;
import io.github.tki_sor.veilmatics.server.RopewayStationBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import static io.github.tki_sor.veilmatics.client.WorkshopOverlay.part;

/// Trace only the metal that will be paid for. An open hoist can frame
/// a machine on the floor below; neither a trolley nor its cargo is copied.
final class HoistGhost {
    private HoistGhost() {}

    static boolean draw(Vec3 center, BlockState state, GizmoStyle ink) {
        var block = state.getBlock();
        if (block instanceof CraneRailBlock || block instanceof BridgeCraneBlock) {
            rail(center, state, ink);
        } else if (block instanceof CraneStopBlock) {
            stop(center, state, ink);
        } else if (block instanceof CraneIndexerBlock) {
            part(center, Direction.NORTH, ink, 2,0,2, 14,4,14);
            part(center, Direction.NORTH, ink, 2,4,3.5, 14,6.3,12.5);
        } else if (block instanceof RopewayStationBlock || block instanceof RopeMastBlock) {
            tower(center, state, ink);
        } else if (block instanceof FreightDispatcherBlock) {
            var f = state.getValue(FreightDispatcherBlock.FACING);
            part(center,f,ink, .25,0,.3, 15.75,4.875,15.6);
            part(center,f,ink, .35,4.875,.75, 3.3,9.65,11.25);
            part(center,f,ink, 12.7,4.875,.75, 15.65,9.65,11.25);
            part(center,f,ink, 1.15,4.875,12.6, 14.85,10.4,15.25);
            if (GalleryGhost.close(center)) {
                double x = 5.57 + 1.75 * state.getValue(FreightDispatcherBlock.LOT);
                part(center,f,ink, x-.65,10,12.63, x+.65,10.69,15.29);
            }
            WorkshopOverlay.facingArrow(center.add(0,.03,0),f,ink.stroke());
        } else if (block instanceof RopeLoaderBlock) {
            // FACING marks the belt mouth, not an unconditional output.
            var f = state.getValue(RopeLoaderBlock.FACING);
            part(center,f,ink, .25,0,.2, 15.75,1.34,15.8);
            part(center,f,ink, .33,3,13.24, 2.4,13,15.5);
            part(center,f,ink, 13.55,3,13.24, 15.63,13,15.5);
            part(center,f,ink, 3,5.68,.25, 13,7,1.93);
        } else if (block instanceof RopeTurnBlock) {
            var f = state.getValue(RopeTurnBlock.FACING);
            part(center,f,ink, 0,0,0, 16,1.75,16);
            part(center,f,ink, 0,14.75,0, 16,16,16);
            posts(center,f,ink, 0,1.75,14.75,2);
        } else if (block instanceof TransportBlock.Lift) {
            lift(center,state.getValue(TransportBlock.Lift.LANDINGS),ink);
            if (state.getValue(TransportBlock.Lift.GEARED)) for (var side : Direction.Plane.HORIZONTAL) {
                part(center,side,ink, 2,2.6,.96, 14,4.65,2);
                part(center,side,ink, 5.71,2.82,.24, 10.29,6.44,1.94);
            }
        } else if (block instanceof LandingHeadBlock) {
            var f = state.getValue(TransportBlock.FACING);
            part(center,f,ink, 1,0,1, 15,2,15);
            part(center,f,ink, 3,5.5,0, 13,7,15.7);
            part(center,f,ink, 0,2,0, 3,7.8,16);
            part(center,f,ink, 13,2,0, 16,7.8,16);
            if (GalleryGhost.close(center)) {
                part(center,f,ink, .5,7.8,10, 2.5,13,16);
                part(center,f,ink, 13.5,7.8,10, 15.5,13,16);
            }
            WorkshopOverlay.facingArrow(center.add(0,-.5,0),f,ink.stroke());
        } else return false;
        return true;
    }

    private static Direction negative(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.WEST : Direction.NORTH;
    }

    private static void rail(Vec3 c, BlockState state, GizmoStyle ink) {
        boolean drive = state.getBlock() instanceof BridgeCraneBlock;
        var f = drive ? state.getValue(BridgeCraneBlock.FACING) : negative(state.getValue(CraneRailBlock.AXIS));
        double end = drive ? 13.5 : 16;
        boolean near = GalleryGhost.close(c);
        part(c,f,ink, 3,14.5,0, 13,16,end);
        part(c,f,ink, 6.75,10.25,0, 9.25,14.5,end);
        if (near) part(c,f,ink, 3.5,9,0, 12.5,10.25,end);
        if (drive) {
            part(c,f,ink, 1.5,4,13.5, 14.5,16,16);
            return;
        }
        if (state.getValue(CraneRailBlock.LOW)) buffer(c,f,ink,near);
        if (state.getValue(CraneRailBlock.HIGH)) buffer(c,f.getOpposite(),ink,near);
        // LEFT is the negative perpendicular in world coordinates, not
        // the driver's left. The block rotates these bits with the plan.
        var side = f.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
        if (state.getValue(CraneRailBlock.LEFT)) part(c,side,ink, 5,14,0, 11,15.5,3);
        if (state.getValue(CraneRailBlock.RIGHT)) part(c,side.getOpposite(),ink, 5,14,0, 11,15.5,3);
    }

    private static void buffer(Vec3 c, Direction f, GizmoStyle ink, boolean near) {
        part(c,f,ink, 1.25,8,0, 14.75,9,1.125);
        if (!near) return;
        part(c,f,ink, 1.25,9,0, 3,14.25,1.125);
        part(c,f,ink, 13,9,0, 14.75,14.25,1.125);
    }

    private static void stop(Vec3 c, BlockState state, GizmoStyle ink) {
        var f = negative(state.getValue(CraneStopBlock.AXIS));
        part(c,f,ink, 2.5,1.125,1, 13.5,4,15);
        if (!GalleryGhost.close(c)) return;
        part(c,f,ink, 3,0,2, 6,1.125,14);
        part(c,f,ink, 10,0,2, 13,1.125,14);
        // Drop is measured from the rail, one block below the plate.
        // Let real floors occlude the witness. It marks a destination,
        // not a guarantee that there is a bin or a powered route there.
        var top = c.add(0,-.98,0);
        var bed = c.add(0,-.48-CraneStopBlock.depth(state),0);
        boolean pick = state.getValue(CraneStopBlock.SOURCE);
        Gizmos.arrow(pick ? bed : top, pick ? top : bed, ink.stroke(), 1.55f);
        var across = f.getClockWise();
        Gizmos.line(bed.relative(across,-.19),bed.relative(across,.19),ink.stroke(),1.65f);
    }

    private static void tower(Vec3 c, BlockState state, GizmoStyle ink) {
        var f = state.getValue(RopewayStationBlock.FACING);
        boolean head = state.getValue(RopeMastBlock.CROWN);
        part(c,f,ink, 0,0,.5, 16,1.75,5.22);
        part(c,f,ink, 0,0,10.78, 16,1.75,16);
        double y = head ? 14.75 : 16;
        part(c,f,ink, 0,1.75,1, 1.25,y,3.5);
        part(c,f,ink, 14.75,1.75,1, 16,y,3.5);
        part(c,f,ink, 0,1.75,12, 1.25,16,16);
        part(c,f,ink, 14.75,1.75,12, 16,16,16);
        if (head) {
            part(c,f,ink, 0,14.75,.5, 1.25,16,11);
            part(c,f,ink, 14.75,14.75,.5, 16,16,11);
            part(c,f,ink, 1.25,14.8,.875, 14.75,15.8,2.5);
        }
    }

    private static void posts(Vec3 c, Direction f, GizmoStyle ink, double inset, double from, double to, double width) {
        double far = 16 - inset - width;
        for (int i = 0; i < 4; i++) {
            double x = (i & 1) == 0 ? inset : far;
            double z = (i & 2) == 0 ? inset : far;
            part(c,f,ink, x,from,z, x+width,to,z+width);
        }
    }

    private static void lift(Vec3 c, int bays, GizmoStyle ink) {
        posts(c,Direction.NORTH,ink, 2,0,16,2);
        var face = Direction.NORTH;
        for (; bays != 0; bays >>>= 1, face = face.getClockWise()) {
            if ((bays & 1) == 0) continue;
            part(c,face,ink, 2,8,0, 4,10.5,2);
            part(c,face,ink, 12,8,0, 14,10.5,2);
        }
        WorkshopOverlay.verticalArrow(c,Direction.UP,ink.stroke());
    }
}
