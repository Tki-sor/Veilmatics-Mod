package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;

/// The water jacket and the refractory liner have separate floors and scales.
/// A stream or a cauldron outside the machine does not fill either window.
final class QuenchWorks {
    private static final int DEEP = 0xff173951, COOL = 0xff3997ae, SKY = 0xff66cfd3;
    private static final int SLAG = 0xff8c3522, CORE = 0xffe36226, HEAT = 0xffffc961;

    private QuenchWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        var pos = s.blockPos;
        double d2 = pos.distToCenterSqr(camera.pos);
        if (d2 > 56 * 56) return;
        boolean near = d2 < 20 * 20;
        var eye = new SolidView((camera.pos.x-pos.getX())*16, (camera.pos.y-pos.getY())*16,
                (camera.pos.z-pos.getZ())*16);
        poses.pushPose();
        poses.scale(.0625f, .0625f, .0625f);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            var view = new Window(eye, pose, sink, s.lightCoords);
            view.gate(s);
            if (s.level > 0) view.jacket(11.53f + s.level*2.36f, near, s.phase);
            if (s.mark > 0) view.core(11.53f + s.mark*2.52f, near, s.phase);
            if (s.active && d2 < 32*32) view.strike(s.phase, near);
        });
        poses.popPose();
    }

    private record Window(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light) {
        /// On outdoor builds both sight glasses can be empty even during
        /// a real delivery. Read the outlet, not either fluid level.
        private void gate(VesselRenderer.State s) {
            var side = Port.product(s.outlets);
            float lift = s.mode == ProcessBuffer.JAMMED ? 1.14f : .36f;
            if (side == Port.UP) {
                LiquidMesh.solid(eye, pose, sink, light, 6.61f,14.21f,6.61f,9.39f,14.25f+lift,9.39f,s.pilot);
                return;
            }
            boolean drop = side == Port.DOWN;
            float y = drop ? 14.25f : 14.75f;
            var face = switch (side) {
                case LEFT -> s.facing.getCounterClockWise();
                case RIGHT -> s.facing.getClockWise();
                case REAR -> s.facing.getOpposite();
                default -> s.facing;
            };
            float rim = drop ? 3.50f : 7.15f;
            float x = 8 + face.getStepX() * rim;
            float z = 8 + face.getStepZ() * rim;
            float half = drop ? 2.12f : 2.52f;
            float depth = drop ? .46f : .55f;
            float w = face.getStepX() == 0 ? half : depth;
            float d = face.getStepZ() == 0 ? half : depth;
            LiquidMesh.solid(eye,pose,sink,light,x-w,y-.12f,z-d,x+w,y+lift,z+d,s.pilot);
        }

        private void water(float x, float z, float u, float v, float y) {
            LiquidMesh.solid(eye, pose, sink, light, x,11.51f,z,u,y,v, SKY,COOL,DEEP);
        }

        private void jacket(float y, boolean near, float phase) {
            water(2.5f,1.52f,13.5f,4,y);
            water(2.5f,12,13.5f,14.48f,y);
            water(1.52f,2.5f,2.5f,13.5f,y);
            water(13.5f,2.5f,14.48f,13.5f,y);
            water(2.5f,4,4,12,y);
            water(12,4,13.5f,12,y);
            if (!near || eye.y() <= y) return;
            // Dark inside wall, broken edge highlight. No motion while the batch is idle.
            LiquidMesh.cap(pose,sink,light,4,y+.012f,3.58f,12,4,COOL);
            LiquidMesh.cap(pose,sink,light,3.58f,y+.012f,4,4,12,COOL);
            LiquidMesh.cap(pose,sink,light,7,y+.012f,12,12,12.25f,0xffb1efde);
            LiquidMesh.cap(pose,sink,light,12,y+.012f,9,12.25f,12,0xffb1efde);
            if (phase > .2f && phase < .85f) {
                float ring = (phase-.2f)/.65f;
                float rim = 3.55f - 1.94f*ring;
                float half = 2.6f*(1-ring);
                LiquidMesh.cap(pose,sink,light,8-half,y+.024f,rim-.09f,8+half,rim+.09f,0xffa5e0d7);
                LiquidMesh.cap(pose,sink,light,8-half,y+.024f,15.91f-rim,8+half,16.09f-rim,0xffa5e0d7);
            }
        }

        private void core(float y, boolean near, float phase) {
            if (eye.y() <= y) return; // Refractory walls enclose all four sides.
            int hot = LightCoordsUtil.lightCoordsWithEmission(light, 11);
            LiquidMesh.cap(pose,sink,hot,5,y,5,11,6.5f,CORE);
            LiquidMesh.cap(pose,sink,hot,5,y,9.5f,11,11,CORE);
            LiquidMesh.cap(pose,sink,hot,5,y,6.5f,6.5f,9.5f,CORE);
            LiquidMesh.cap(pose,sink,hot,9.5f,y,6.5f,11,9.5f,CORE);
            if (!near) return;
            float push = stroke(phase)*.42f;
            LiquidMesh.cap(pose,sink,hot,5.01f,y+.014f,5,7.25f,5.65f,SLAG);
            LiquidMesh.cap(pose,sink,hot,5.01f,y+.014f,5.65f,5.53f,7.94f,SLAG);
            LiquidMesh.cap(pose,sink,hot,8.65f,y+.014f,5.63f-push,10.1f,6.03f-push,HEAT);
            LiquidMesh.cap(pose,sink,hot,9.88f+push,y+.014f,7.45f,10.24f+push,10.05f,HEAT);
            LiquidMesh.cap(pose,sink,hot,7.3f,y+.014f,10.37f,9.13f,11,SLAG);
            LiquidMesh.cap(pose,sink,hot,5.49f,y+.014f,9.94f,6.73f,10.47f,HEAT);
        }

        private static float stroke(float phase) {
            // Short positive knock, longer spring return. Only the server can release the die.
            if (phase <= 0 || phase >= 1) return 0;
            float t = phase < .25f ? phase*4 : (1-phase)/.75f;
            return t*t*(3-2*t);
        }

        /// Four shoes spring apart across the jacket so the stroke reads from above.
        private void strike(float phase, boolean near) {
            float lift = stroke(phase);
            if (lift < .01f) return;
            float travel = 1.16f*lift*lift;
            float seat = near ? 14.62f + .7f*lift : 14.62f;
            for (int sx=-1; sx<=1; sx+=2) for (int sz=-1; sz<=1; sz+=2) {
                float x = 8 + sx*3.125f, z = 8 + sz*3.125f;
                if (near) LiquidMesh.solid(eye,pose,sink,light,x-.65f,14.62f,z-.65f,x+.65f,seat,z+.65f,
                        0xff966049,0xff6b4234,DEEP);
                x += sx*travel;
                z += sz*travel;
                LiquidMesh.solid(eye,pose,sink,light,x-.83f,seat,z-.83f,x+.83f,14.62f+lift*1.25f,z+.83f,
                        0xffaec9c5,0xff516a7d,DEEP);
            }
        }
    }
}
