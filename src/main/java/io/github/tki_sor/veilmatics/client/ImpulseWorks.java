package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;

/// The inlet end carries the small wheel. Each successive stage has a
/// greater sweep. The phase comes from paid work (including partial draws),
/// not the client's clock, so an isolated rotor visibly comes to rest.
final class ImpulseWorks {
    private static final int DARK=0xff29313c, STEEL=0xff68818c, RIM=0xffc2d8d7;
    private static final int COPPER=0xffb5673f, LIGHT=0xffefb972, OXIDE=0xff68352a, INLAY=0xff60ccb2;

    private ImpulseWorks() {}

    /// The two copper drums share a transverse shaft. Only the raised
    /// vanes move; the barrels and their brass bearings are baked.
    private static void exhaust(VesselRenderer.State s, SolidView eye, PoseStack.Pose pose,
                                com.mojang.blaze3d.vertex.VertexConsumer sink, double d2) {
        if (eye.y() > 11) {
            LiquidMesh.cap(pose, sink, s.pilot.light(s.lightCoords), 6.04f, 11.04f, 1.06f, 9.96f, 3.05f, s.pilot.top());
            if (s.level > 0 && d2 < 32*32)
                LiquidMesh.cap(pose, sink, s.lightCoords, 5.81f, 10.35f, 12.69f, 5.81f + 4.38f*s.level, 14.61f,
                        s.level >= 1 ? LIGHT : INLAY);
        }
        if (d2 > 32*32) return;
        var local = eye.relativeTo(0, 7.06, 2.45).pitched(Math.toDegrees(s.shaftAngle));
        var rotor = pose.copy();
        rotor.translate(0, 7.06f, 2.45f);
        rotor.rotate(Axis.XP, s.shaftAngle);
        for (float x : BARRELS) {
            LiquidMesh.solid(local, rotor, sink, s.lightCoords, x, 1, -.43f, x+2.66f, 1.53f, .43f, RIM, STEEL, DARK);
            LiquidMesh.solid(local, rotor, sink, s.lightCoords, x, -1.53f, -.43f, x+2.66f, -1, .43f, LIGHT, COPPER, OXIDE);
            if (d2 > 21*21) continue;
            LiquidMesh.solid(local, rotor, sink, s.lightCoords, x, -.43f, 1, x+2.66f, .43f, 1.53f, STEEL, DARK, OXIDE);
            LiquidMesh.solid(local, rotor, sink, s.lightCoords, x, -.43f, -1.53f, x+2.66f, .43f, -1, LIGHT, OXIDE, COPPER);
        }
    }

    private static final float[] BARRELS = {2.63f, 10.71f};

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
            if (s.kind == VesselRenderer.State.EXHAUST) {
                exhaust(s, eye, pose, sink, d2);
                return;
            }
            for (int i=0;i<3;i++) {
                float z=5.73f+2.33f*i;
                float r=4.63f-.69f*i;
                int tip=i==1?RIM:LIGHT, face=i==1?STEEL:COPPER, trim=i==1?DARK:OXIDE;
                if (d2>32*32) {
                    // Do not rotate subpixel details or emit 24 vanes in a distant district.
                    LiquidMesh.solid(eye,pose,sink,s.lightCoords,8-r*.8f,8-r*.8f,z-.4f,8+r*.8f,8+r*.8f,z+.4f,
                            tip,face,trim);
                    continue;
                }
                LiquidMesh.solid(eye,pose,sink,s.lightCoords,6.33f,6.33f,z-.54f,9.67f,9.67f,z+.54f,
                        tip,face,trim);
                float phase=s.shaftAngle + ((i&1)==1 ? -.3926991f : 0);
                // Two sets of crossed blades on one hub. Rotate the observer
                // into their frame, then emit only the faces seen from here.
                for (int pair=0;pair<2;pair++) {
                    float angle=phase+pair*.7853982f;
                    float c=(float)Math.cos(angle), sn=(float)Math.sin(angle);
                    double dx=eye.x()-8, dy=eye.y()-8;
                    var local=new SolidView(dx*c+dy*sn,-dx*sn+dy*c,eye.z()-z);
                    var axis=pose.copy();
                    axis.translate(8,8,z);
                    axis.rotate(Axis.ZP,angle);
                    int trimMark=pair==0?INLAY:tip;
                    LiquidMesh.solid(local,axis,sink,s.lightCoords,-.5f,1.22f,-.4f,.5f,r,.4f,trimMark,face,trim);
                    LiquidMesh.solid(local,axis,sink,s.lightCoords,-.5f,-r,-.4f,.5f,-1.22f,.4f,face,face,trim);
                    LiquidMesh.solid(local,axis,sink,s.lightCoords,1.22f,-.5f,-.4f,r,.5f,.4f,tip,face,trim);
                    LiquidMesh.solid(local,axis,sink,s.lightCoords,-r,-.5f,-.4f,-1.22f,.5f,.4f,tip,face,trim);
                }
            }
            if (eye.y()>13.36) {
                // Separate the live tip from the residual steam column:
                // a primed but disconnected turbine is not generating.
                var lens = s.pilot;
                LiquidMesh.cap(pose,sink,lens.light(s.lightCoords),9.02f,13.43f,2,10.83f,3.6f,lens.top());
                if (d2<=24*24) {
                    LiquidMesh.cap(pose,sink,s.lightCoords,5.22f,13.40f,2,8.82f,3.6f,DARK);
                    if (s.level>0) LiquidMesh.cap(pose,sink,s.lightCoords,5.32f,13.45f,2.09f,
                            5.32f+3.40f*s.level,3.51f,INLAY);
                }
            }
            if (d2>24*24) return;
            if (s.boosted) {
                int bright=LightCoordsUtil.lightCoordsWithEmission(s.lightCoords,6);
                LiquidMesh.solid(eye,pose,sink,bright,6.52f,15.79f,11.9f,9.48f,15.96f,14.1f,
                        0xffffedc8,LIGHT,COPPER);
            }
        });
        poses.popPose();
    }
}
