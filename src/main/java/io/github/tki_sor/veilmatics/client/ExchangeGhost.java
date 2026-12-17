package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopOverlay.part;

import io.github.tki_sor.veilmatics.server.CellDockBlock;
import io.github.tki_sor.veilmatics.server.CellRackBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/// Draw only the rack joints a cell can actually cross. A dock can border
/// a changer without either of them being connected to a battery bank.
final class ExchangeGhost {
    private static final Direction[] FACES = Direction.values();
    private static final Direction NORTH = Direction.NORTH;

    private ExchangeGhost() {}

    /// Interior faces are already known from the captured drawing. At a
    /// quoted edge, don't confuse a joined belt with a rack.
    static int existing(BlockPos pos, BlockState state, int edges) {
        if (edges == 0) return 0;
        var level = Minecraft.getInstance().level;
        if (level == null) return 0;
        int joints = 0;
        for (var side : FACES) {
            int bit = 1 << side.ordinal();
            if ((edges & bit) == 0) continue;
            var adjacent = PowerCableBlock.loaded(level, pos.relative(side));
            if (adjacent != null && CellRackBlock.joint(state, adjacent)) joints |= bit;
        }
        return joints;
    }

    static void draw(BlockPos pos, Vec3 c, BlockState state, GizmoStyle ink, int joints) {
        boolean hand = joints == HydroGhost.NEW_PART;
        if (hand)
            joints = WorkshopPlan.preview().size() == 1 ? existing(pos, state, 63) : 0;
        boolean close = GalleryGhost.close(c);
        var thin = GizmoStyle.strokeAndFill(0xb5000000 | (ink.stroke() & 0xffffff), 1.2f, 0);
        if (state.getBlock() instanceof CellRackBlock) {
            part(c,NORTH,ink, 1,0,1, 15,3.9,15);
            part(c,NORTH,ink, 6.45,3.9,6.45, 9.55,15.4,9.55);
            if (close) for (var face : Direction.Plane.HORIZONTAL) {
                // The open fingers are useful; a solid placeholder in every
                // bay would hide both the line below and the empty sockets.
                var foot = c.relative(face,.37).relative(face.getCounterClockWise(),.23).add(0,-.26,0);
                var top = foot.add(0,.47,0);
                Gizmos.line(foot,top,ink.stroke(),1.65f).setAlwaysOnTop();
                Gizmos.line(top,top.relative(face.getOpposite(),.27),ink.stroke(),1.65f).setAlwaysOnTop();
            }
        } else if (state.getBlock() instanceof CellDockBlock) {
            part(c,NORTH,ink, .25,0,.25, 15.75,6.75,15.75);
            if (close) {
                part(c,NORTH,thin, 1.05,6.75,1.05, 4.9,9.65,4.9);
                part(c,NORTH,thin, 11.1,6.75,11.1, 14.95,9.65,14.95);
            }
            if (hand) {
                var cell = GizmoStyle.strokeAndFill(ink.stroke(), 1.7F, CellDockBlock.isFull(state) ? ink.stroke() : 0);
                part(c,NORTH,cell, 4.8,7.1,6, 10.75,7.7,10);
                part(c,NORTH,cell, 10.75,7.1,7.2, 11.85,7.7,8.8);
            }
        } else {
            part(c,NORTH,ink, 1,0,1, 15,5.2,15);
            Gizmos.circle(c.add(0,.02,0),.37F,CircleGizmo.Plane.XZ,ink).setAlwaysOnTop();
            if (close) part(c,NORTH,thin, 6,5.2,6, 10,10,10);
        }
        for (var side : FACES) {
            if ((joints & 1 << side.ordinal()) == 0) continue;
            if (side.getAxis().isHorizontal()) part(c,side,ink, 5.5,2,0, 10.5,4,1.75);
            else {
                double y = side == Direction.UP ? 14 : 0;
                part(c,NORTH,ink, 5.5,y,5.5, 10.5,y+2,10.5);
            }
        }
    }
}
