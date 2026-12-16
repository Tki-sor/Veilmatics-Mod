package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion.Carrier;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;

/// A clamping arm and a second placement arm share a fixed die. The clutch follows
/// server-paid work. An idle table has no moving links, orbit, light chase or output.
final class AssemblyWorks {
    private static final int GOLD = 0xFFFFCC78, COPPER = 0xFFC06E3B, DARK = 0xFF192A3B;
    private static final int STEEL = 0xFF66889A, PEARL = 0xFFD6EADB, INK = 0xFF101E2B;
    private static final AssemblyMotion.Arm LEFT_REST = AssemblyMotion.arm(false, 0);
    private static final AssemblyMotion.Arm RIGHT_REST = AssemblyMotion.arm(true, 0);

    private AssemblyWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 56 * 56) return;
        boolean detail = distance < 18 * 18;
        boolean near = distance < 34 * 34;
        var eye = SolidView.facing(camera.pos.x() - s.blockPos.getX() - .5,
                camera.pos.y() - s.blockPos.getY() - .5, camera.pos.z() - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case EAST -> -90f;
            case SOUTH -> 180f;
            case WEST -> 90f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        var load = s.cassette;
        float surface = load == null ? 6.045f : load.submit(poses, out, s.lightCoords);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            var table = new Table(pose, pose.copy(), sink, s.lightCoords, eye);
            table.indicators(s);
            table.arm(s.active ? AssemblyMotion.arm(false, s.phase) : LEFT_REST, false, near, detail, surface);
            table.arm(s.active ? AssemblyMotion.arm(true, s.phase) : RIGHT_REST, true, near, detail, surface);
            if (load != null) table.place(load, detail, s.phase);
        });
        poses.popPose();
    }

    private record Table(PoseStack.Pose pose, PoseStack.Pose scratch, VertexConsumer sink, int light, SolidView eye) {
        /// All positions are centres in the same 16-unit space as the baked shoulders.
        private void box(float x, float y, float z, float w, float h, float d, int top, int sides) {
            LiquidMesh.solid(eye, pose, sink, light, x-w/2, y-h/2, z-d/2, x+w/2, y+h/2, z+d/2, top, sides, INK);
        }

        private void link(float x, float z, float x2, float z2, float y, int plate, boolean detail) {
            scratch.set(pose);
            scratch.translate(x,y,z);
            scratch.rotate(Axis.YP, (float) Math.atan2(x2-x, z2-z));
            float sin = (x2 - x) / AssemblyMotion.LINK, cos = (z2 - z) / AssemblyMotion.LINK;
            double u = eye.x() - x, v = eye.z() - z;
            var local = new SolidView(u*cos - v*sin, eye.y()-y, u*sin + v*cos);
            LiquidMesh.solid(local, scratch, sink, light, -.67f,0,0, .67f,1.02f,AssemblyMotion.LINK, plate,STEEL,DARK);
            if (detail && local.y() > 1.02f) {
                LiquidMesh.cap(scratch, sink, light, -.45f,1.035f,.77f,.36f,3.37f,DARK);
                LiquidMesh.cap(scratch, sink, light, -.34f,1.051f,.92f,-.12f,3.23f,GOLD);
            }
        }

        private void arm(AssemblyMotion.Arm arm, boolean right, boolean near, boolean detail, float surface) {
            float sx = arm.anchorX(), sz = AssemblyMotion.SHOULDER_Z;
            float ex = arm.elbowX(), ez = arm.elbowZ();
            float x = arm.jawX(), y = arm.jawY(), z = arm.jawZ();
            int top = right ? PEARL : GOLD, metal = right ? STEEL : COPPER;
            link(sx,sz,ex,ez,11.91f,top,detail);
            link(ex,ez,x,z,10.34f,top,detail);
            box(ex,11.60f,ez,2.09f,3.37f,2.09f,metal,DARK);
            box(x,10.63f,z,1.61f,2.22f,1.78f,top,metal);
            box(sx,12.52f,sz,1.87f,1.65f,1.87f,metal,DARK);
            if (!near) return;
            float pinch = Math.clamp((8.32f - y) / 1.68f, 0f, 1f);
            y += pinch * (surface - 6.045f);
            box(ex,13.25f,ez,1.58f,.58f,1.61f,top,metal);
            box(x,(y+9.55f)/2,z,.65f,9.55f-y,.74f,PEARL,STEEL);
            box(x,y+.22f,z,1.35f,.56f,1.11f,top,metal);
            if (!detail) return;
            box(sx,13.46f,sz,1.13f,.29f,1.17f,PEARL,STEEL);
            box(ex,13.62f,ez,.82f,.31f,.82f,STEEL,DARK);
            for (int i = -1; i <= 1; i += 2) {
                box(x,y-.24f,z+i*.64f,.68f,.71f,.34f,top,metal);
            }
        }

        private void carrier(Carrier c, float originX, float originZ) {
            float x = c.x(), z = c.z(), y = c.y();
            // Only the rear route spans the tall clutch. Side and front
            // skids stay on the deck, leaving the return lane unobstructed.
            if (z > originZ) {
                float rise = y - 5.64f;
                box(originX,5.42f+rise/2,originZ,.74f,rise,.74f,STEEL,DARK);
                box(x,y-.29f,(z+originZ)/2,.69f,.17f,z-originZ+.69f,STEEL,DARK);
            } else if (y > 5.67f) {
                float rise = y - 5.12f;
                box(x,4.9f+rise/2,z,.74f,rise,.74f,STEEL,DARK);
            }
            box(x,y-.13f,z,c.span()+.1f,.22f,c.span()+.1f,STEEL,DARK);
        }

        private void place(AssemblyLoad.Frame load, boolean detail, float phase) {
            var plate = load.plate();
            carrier(plate, 8, 6.26f);
            if (load.returnTrack() != null) carrier(load.returnTrack(), 10.31f, 9.12f);
            if (load.item() == null) {
                // A single silhouette replaces the detailed contents at workshop distance.
                box(plate.x(),plate.y()+.12f,plate.z(),plate.span()*.84f,.23f,plate.span()*.72f,
                        load.formed() ? PEARL : GOLD, load.formed() ? STEEL : COPPER);
            }
            if (!detail || eye.y() <= 5.46f) return;
            float contact = AssemblyMotion.joint(phase);
            if (contact <= .03f) return;
            int lit = LightCoordsUtil.lightCoordsWithEmission(light, Math.round(6 * contact));
            for (int side = -1; side <= 1; side += 2) {
                float x = 8 + side * 2.13f;
                LiquidMesh.cap(pose, sink, lit, x-.18f,5.46f,6.26f-contact,
                        x+.18f,6.26f+contact,RunLight.WORK.still().side());
            }
        }

        private void lens(float x, float y, float z, float w, float d, RunLight.Lens glass) {
            LiquidMesh.solid(eye, pose, sink, glass.light(light),
                    x-w/2, y-.05f, z-d/2, x+w/2, y+.33f, z+d/2,
                    glass.top(), glass.side(), glass.shade());
        }

        /// The inlaid strip follows the clutch. A refusal lights the receiving
        /// edge, not the motor, and stays seated on its rail in all six poses.
        private void indicators(VesselRenderer.State s) {
            boolean jam = s.mode == ProcessBuffer.JAMMED;
            lens(8,7.83f,11.45f,3.76f,.84f,jam ? RunLight.IDLE.still() : s.pilot);
            if (s.active && s.boosted) lens(8,7.44f,12.71f,2.28f,.52f,s.pilot);
            if (!jam) return;
            switch (Port.blocked(s.outlets)) {
                case FRONT -> lens(8,5.51f,.85f,4.38f,.66f,s.pilot);
                case REAR -> lens(8,7.44f,15.24f,4.38f,.99f,s.pilot);
                case LEFT -> lens(.69f,5.88f,6.3f,1.04f,4.38f,s.pilot);
                case RIGHT -> lens(15.31f,5.88f,6.3f,1.04f,4.38f,s.pilot);
                case DOWN -> lens(8,5.42f,6.26f,3.72f,1.04f,s.pilot);
                case UP -> {
                    lens(3,13.32f,12.5f,1.48f,1.48f,s.pilot);
                    lens(13,13.32f,12.5f,1.48f,1.48f,s.pilot);
                }
            }
        }
    }
}
