package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import net.minecraft.util.LightCoordsUtil;

/// The fixed fins and porcelain are in the chunk. Only two actual
/// fluid levels, the ammeter and its current contacts are dynamic.
final class ThermopileWorks {
    private static final int STONE = 0xff212535;
    private static final int WATER = 0xff2793b3, RIM = 0xff8ee2ed;
    private static final int LAVA = 0xffec6b24, LIP = 0xffffbb4d;
    private static final int COPPER = 0xffd28b58;

    private ThermopileWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double d2 = s.blockPos.distToCenterSqr(camera.pos);
        if (d2 > 56*56) return;
        var eye = SolidView.facing(camera.pos.x-s.blockPos.getX()-.5, camera.pos.y-s.blockPos.getY()-.5,
                camera.pos.z-s.blockPos.getZ()-.5, s.facing.getStepX(), s.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f,0,.5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case EAST -> -90f;
            case WEST -> 90f;
            case SOUTH -> 180f;
            default -> 0f;
        });
        poses.scale(.0625f,.0625f,.0625f);
        poses.translate(-8,0,-8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose,sink) -> {
            if (s.level > 0) glass(eye,pose,sink,s.lightCoords,2.07f,5.88f,s.level,RIM,WATER,d2<24*24);
            if (s.mark > 0) glass(eye,pose,sink,LightCoordsUtil.lightCoordsWithEmission(s.lightCoords,10),
                    10.12f,13.93f,s.mark,LIP,LAVA,d2<24*24);
            if (eye.y()>13.73) {
                var lens = s.pilot;
                LiquidMesh.cap(pose,sink,lens.light(s.lightCoords),6.45f,13.73f,2.31f,9.55f,3.29f,lens.top());
            }
            if (d2>30*30) return;
            if (eye.z()<1.92) {
                var pivot = pose.copy();
                float angle = (.5f-s.phase)*1.54f;
                float c = (float)Math.cos(angle), sn = (float)Math.sin(angle);
                double dx = eye.x()-8, dy = eye.y()-10.87;
                var local = new SolidView(dx*c+dy*sn,-dx*sn+dy*c,eye.z()-1.67);
                pivot.translate(8,10.87f,1.67f);
                pivot.rotate(Axis.ZP, angle);
                LiquidMesh.solid(local,pivot,sink,s.lightCoords,-.13f,.25f,-.08f,.13f,2.29f,.08f,COPPER,STONE,STONE);
                LiquidMesh.solid(local,pivot,sink,s.lightCoords,-.18f,2.19f,-.1f,.18f,2.72f,.1f,LIP,LAVA,COPPER);
            }
            if (eye.y()>14.97 && s.active) {
                int light = LightCoordsUtil.lightCoordsWithEmission(s.lightCoords,7);
                for (int i=0;i<3;i++) {
                    float z = 4.24f+4.02f*i;
                    LiquidMesh.cap(pose,sink,light,5.67f,15.02f,z,5.67f+4.66f*s.phase,z+.62f,s.pilot.side());
                }
            } else if (s.mode == ProcessBuffer.NO_STOCK || s.mode == ProcessBuffer.DRY) {
                // A little dry-side latch, not a fake residual row of liquid.
                float x = s.mode == ProcessBuffer.DRY ? 3.54f : 12f;
                LiquidMesh.solid(eye,pose,sink,s.lightCoords,x,11.61f,1.68f,x+.6f,12.55f,2.25f,LIP,COPPER,STONE);
            }
        });
        poses.popPose();
    }

    private static void glass(SolidView view, PoseStack.Pose pose, VertexConsumer sink, int light,
                              float x, float end, float ratio, int rim, int side, boolean detail) {
        float high = 3.1f+7.68f*ratio;
        LiquidMesh.solid(view,pose,sink,light,x,3.1f,2.62f,end,high,13.38f,rim,side,STONE);
        if (detail && view.y()>high) {
            LiquidMesh.cap(pose,sink,light,x+.38f,high+.018f,2.96f,end-.44f,12.96f,side);
            LiquidMesh.cap(pose,sink,light,x+.6f,high+.027f,3.56f,x+1.02f,4.88f,rim);
        }
    }
}
