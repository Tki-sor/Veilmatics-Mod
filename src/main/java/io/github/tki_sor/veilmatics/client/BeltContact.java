package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// A carrier is part of the moving tread, not another representation of the
/// stack. The same two shoes pass underneath the parcel across a turn. When
/// queued, they stay under the parcel, dark, even when the rest of the line runs.
final class BeltContact {
    private BeltContact() {}

    static void take(TransportRenderer.State state, Direction entry, Direction exit, float progress,
                     boolean turn, boolean running, boolean near) {
        float yaw = -exit.toYRot();
        if (turn) {
            var incoming = entry.getOpposite();
            yaw = -incoming.toYRot() + progress * (incoming.getClockWise() == exit ? -90F : 90F);
        }
        state.shoeAngle = yaw;
        state.shoe = (running ? RunLight.WORK : RunLight.OFF).still();
        state.fine = near;
    }

    /// A missed delivery can be normal at a timed inlet. Require a whole
    /// standard retry on the same load. Only the end stop signals the jam:
    /// the queue behind it has no other lamps to pulse or world to inspect.
    static RunLight.Lens pressure(long tick, float partial, BlockPos at, float age, int duration) {
        return age - duration < TransportBlock.INTERVAL ? RunLight.IDLE.still()
                : RunLight.BLOCKED.at(tick, partial, at);
    }

    static void tread(TransportRenderer.State state, PoseStack poses, SubmitNodeCollector collector) {
        var shoe = state.shoe;
        int world = state.lightCoords;
        int light = shoe.light(world);
        boolean fine = state.fine;
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, state.shoeAngle);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            // Flush top faces only. No full 3D frame behind a flat item.
            LiquidMesh.cap(pose, out, world, -.223F, .0025F, -.156F, .223F, .156F, 0xff172831);
            if (fine) {
                LiquidMesh.cap(pose, out, world, -.244F, .005F, -.124F, -.203F, .124F, 0xff445963);
                LiquidMesh.cap(pose, out, world, .203F, .005F, -.124F, .244F, .124F, 0xff445963);
            }
            LiquidMesh.cap(pose, out, light, -.246F, .007F, -.103F, -.203F, .035F, shoe.side());
            LiquidMesh.cap(pose, out, light, .203F, .007F, -.103F, .246F, .035F, shoe.side());
        });
        poses.popPose();
    }
}
