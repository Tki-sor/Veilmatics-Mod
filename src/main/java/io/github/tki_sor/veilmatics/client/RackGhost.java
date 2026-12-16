package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopOverlay.part;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PalletFrameBlock;
import io.github.tki_sor.veilmatics.server.PalletRackBlock;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.TwinOutfeedBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// A locker door or lift guide is not a fixed item output. Show its actual
/// opening, with the carrier parked at floor zero and all shelves empty.
final class RackGhost {
    private static final Direction[] FACES = Direction.values();

    private RackGhost() {}

    static boolean shows(BlockState state) {
        return state.getBlock() instanceof PalletFrameBlock || state.getBlock() instanceof TwinOutfeedBlock
                || WorksCrateBlock.accepts(state);
    }

    static int standard(BlockState state) {
        if (!(state.getBlock() instanceof TwinOutfeedBlock)) return 0;
        var front = state.getValue(TwinOutfeedBlock.FACE);
        var twin = PortStencil.TWIN;
        return 1 << twin.standard(Role.PRODUCT, front).ordinal() | 1 << twin.standard(Role.BYPRODUCT, front).ordinal();
    }

    static double draw(Vec3 c, BlockState state, GizmoStyle ink, int inlet, int outlets) {
        boolean near = Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(c) < 28 * 28;
        var lip = GizmoStyle.strokeAndFill(0xb0000000 | (ink.stroke() & 0xffffff), 1, ink.fill());
        if (WorksCrateBlock.accepts(state)) {
            door(c, state, ink, lip);
            return 1;
        }
        if (state.getBlock() instanceof TwinOutfeedBlock) {
            var face = state.getValue(TwinOutfeedBlock.FACE);
            // The two fixed runners and split deck stay put even if the
            // two deliveries are redirected through non-default ports.
            part(c,face,lip, 2,1.35,1.5, 14,3.8,14.5);
            part(c,face,ink, .75,3.8,1, 7.4,5.25,14.85);
            part(c,face,ink, 8.6,3.8,1, 15.25,5.25,14.85);
            if (near) {
                part(c,face,lip, 1,0,1, 15,1.35,4);
                part(c,face,lip, 1,0,12, 15,1.35,15);
                part(c,face,lip, 7.44,4.5,10.6, 8.56,6.72,14);
            }
            if (inlet == 0) return 6.9/16;
            var home = inlet < 0 ? PortStencil.TWIN.standard(Role.FEED, face)
                    : FACES[Integer.numberOfTrailingZeros(inlet)];
            double y = TwinOutfeedRenderer.deckY(Math.max(0,home.getStepY()));
            if (outlets <= 0) outlets = standard(state);
            var tracks = TwinTracks.at(home, FACES[Integer.numberOfTrailingZeros(outlets)],
                    FACES[Integer.numberOfTrailingZeros(Integer.highestOneBit(outlets))]);
            for (int i = 0; i < 2; i++) {
                var slide = i == 0 ? tracks.first() : tracks.second();
                double x = slide.homeX(), z = slide.homeZ();
                part(c,Direction.NORTH,ink, x-2.24,y,z-2.24, x+2.24,y+1.03,z+2.24);
            }
            return (y+1.03)/16;
        }
        var face = state.getValue(PalletFrameBlock.FACE);
        if (state.getBlock() instanceof PalletRackBlock) {
            part(c,face,ink, 0,0,0, 2,16,2);
            part(c,face,ink, 14,0,0, 16,16,2);
            part(c,face,lip, 0,0,13, 16,16,16);
            for (int y = 0; y <= 15; y += (near ? 5 : 15))
                part(c,face,y == 0 || y == 15 ? ink : lip, 0,y,3, 16,y+1,13);
        } else {
            part(c,face,ink, 0,0,.75, 16,6,16);
            part(c,face,ink, 0,6,0, 2,16,2);
            part(c,face,ink, 14,6,0, 16,16,2);
            part(c,face,lip, 0,7,12, 16,15,16);
            part(c,face,ink, 2.1,6.5,.22, 13.9,7.5,2.94);
            if (near) {
                part(c,face,lip, 2,7,3.5, 14,13,4.5);
                part(c,face,lip, 4,14,6, 12,15,11);
            }
        }
        return 1;
    }

    private static void door(Vec3 c, BlockState state, GizmoStyle ink, GizmoStyle lip) {
        var face = state.getValue(BarrelBlock.FACING);
        var panel = c.relative(face, .498);
        Gizmos.cuboid(new AABB(c,c).inflate(.5), ink).setAlwaysOnTop();
        if (state.is(Blocks.BARREL)) {
            var plane = switch (face.getAxis()) {
                case X -> CircleGizmo.Plane.YZ;
                case Y -> CircleGizmo.Plane.XZ;
                case Z -> CircleGizmo.Plane.XY;
            };
            Gizmos.circle(panel, .37f, plane, lip).setAlwaysOnTop();
            return;
        }
        var right = face.getAxis().isHorizontal() ? face.getClockWise() : Direction.EAST;
        var down = face == Direction.UP ? Direction.NORTH : face == Direction.DOWN ? Direction.SOUTH : Direction.DOWN;
        var inset = c.relative(face, (8-1.125)/16);
        var latch = panel.relative(down, 4.5/16);
        var a = inset.relative(right,-.375);
        var b = inset.relative(right,.375);
        Gizmos.rect(a.relative(down,-.375), b.relative(down,-.375), b.relative(down,.375), a.relative(down,.375),
                lip).setAlwaysOnTop();
        Gizmos.line(latch.relative(right,-.1875), latch.relative(right,.1875), ink.stroke(), 3).setAlwaysOnTop();
    }
}
