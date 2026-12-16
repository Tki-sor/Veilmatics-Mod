package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopOverlay.part;

import io.github.tki_sor.veilmatics.server.JigTableBlock;
import io.github.tki_sor.veilmatics.server.LocatorTableBlock;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import io.github.tki_sor.veilmatics.simulation.GripperMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/// A survey describes hardware, not a snapshot of parts being carried.
/// Park the wrist and die as the renderers do on a fresh, empty machine.
final class BenchGhost {
    private static final GripperMotion.Pose WRIST = GripperMotion.solve(0, 5, 11, 0);
    private static final FittingMotion.Pose HEAD = FittingMotion.sample(0, 0, 0, -1, -1);
    private BenchGhost() {}

    /// Return the height of the outgoing lip. The arrow is applied separately
    /// from the filed port layout: changing an outlet does not rotate the base.
    static double draw(Vec3 center, BlockState state, GizmoStyle ink) {
        var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        boolean near = Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(center) < 28 * 28;
        var detail = GizmoStyle.strokeAndFill(0xb0000000 | (ink.stroke() & 0xffffff), 1, ink.fill());
        if (state.getBlock() instanceof PickerArmBlock) {
            picker(center, facing, state.getValue(PickerArmBlock.ROTARY), ink, detail, near);
            return 9.0/16;
        }
        if (state.getBlock() instanceof JigTableBlock) {
            part(center, facing, ink, 0,0,0, 16,12,16);
            // The table renderer's +Z points to the front and +X to its
            // left, opposite the north-facing static model coordinates.
            double x = 8 - HEAD.x(), z = 8 - HEAD.z();
            if (near) {
                for (int side = -1; side <= 1; side += 2) {
                    double post = 8 + side * 7.07;
                    part(center, facing, detail, post-.81,12,z-1.32, post+.81,16.15,z+1.32);
                }
            }
            part(center, facing, ink, 1.59,14.75,z-.95, 14.41,15.33,z+.95);
            if (near) part(center, facing, ink, x-1.17,13.98,z-1.03, x+1.17,16.48,z+1.03);
            return 12.0/16;
        }
        if (state.getBlock() instanceof LocatorTableBlock) {
            part(center, facing, ink, 0,0,0, 16,10,16);
            for (int side = -1; side <= 1; side += 2) {
                double jaw = 8 + side * 7.18;
                part(center, facing, detail, jaw-.63,10,2.17, jaw+.63,10.97,13.83);
            }
            return 10.0/16;
        }

        // The tray has an open 12 px well, not a belt. Its short front tab
        // gives the local slot orientation without promising a direction of travel.
        part(center, facing, ink, 0,0,0, 16,3,16);
        var well = center.add(0,-4.0/16,0);
        if (near) {
            for (int sign = -1; sign <= 1; sign += 2) {
                double edge = sign * 6.0/16;
                joint(well.add(edge,0,-.375), well.add(edge,0,.375), detail);
                joint(well.add(-.375,0,edge), well.add(.375,0,edge), detail);
            }
        }
        var tab = well.relative(facing,.44);
        var across = facing.getClockWise();
        Gizmos.line(tab.relative(across,-.125), tab.relative(across,.125), ink.stroke(), 2.8f).setAlwaysOnTop();
        return .25;
    }

    private static void picker(Vec3 center, Direction facing, boolean rotary, GizmoStyle ink,
                               GizmoStyle detail, boolean near) {
        part(center, facing, ink, 1,0,1, 15,4.65,15);
        part(center, facing, detail, 3.52,4.65,3.52, 12.48,6.57,12.48);
        if (rotary) part(center, facing, ink, 4.58,6.57,4.58, 11.42,7.13,11.42);
        var axis = center.add(0,(GripperMotion.PIN-8)/16,0);
        var elbow = center.relative(facing,-WRIST.elbowR()/16).add(0,(WRIST.elbowY()-8)/16,0);
        var head = center.relative(facing,-WRIST.reach()/16).add(0,(WRIST.height()+GripperMotion.WRIST-8)/16,0);
        if (near) {
            part(center, facing, detail, 5.52,6.57,6.48, 10.48,8.97,9.52);
            part(center, facing, detail, 5.57,12.92,11.94, 10.43,14.54,14.07);
        }
        Gizmos.line(axis, elbow, ink.stroke(), 3).setAlwaysOnTop();
        Gizmos.line(elbow, head, ink.stroke(), 2.5f).setAlwaysOnTop();
        if (near) {
            var side = facing.getClockWise();
            for (int sign = -1; sign <= 1; sign += 2) {
                var jaw = head.relative(side, sign * .10);
                Gizmos.line(jaw, jaw.add(0,-GripperMotion.WRIST/16,0), ink.stroke(), 1.7f).setAlwaysOnTop();
            }
        }
    }

    private static void joint(Vec3 from, Vec3 to, GizmoStyle ink) {
        Gizmos.line(from, to, ink.stroke(), ink.strokeWidth()).setAlwaysOnTop();
    }
}
