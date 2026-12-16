package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;

/// A measured pour into the fixed sill, then out via the selected hot-line gland.
/// Only the moving casting lives here. Both piers and the apron are chunk geometry.
final class LadleWorks {
    private static final int COPPER = 0xffc57646, GOLD = 0xffffc47a, PATINA = 0xff753c32;
    private static final int INK = 0xff111b27, STEEL = 0xff415875, EDGE = 0xff96afba;
    private static final int MELT = 0xffff9a30, FIRE = 0xffffdb83, DEEP = 0xffac3c21;

    private LadleWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double d2 = s.blockPos.distToCenterSqr(camera.pos);
        if (d2 > 56*56) return;
        var eye = SolidView.facing(camera.pos.x-s.blockPos.getX()-.5, camera.pos.y-s.blockPos.getY()-.5,
                camera.pos.z-s.blockPos.getZ()-.5, s.facing.getStepX(), s.facing.getStepZ());
        var stroke = s.active ? LadleStroke.at(s.phase) : LadleStroke.PARKED;
        poses.pushPose();
        poses.translate(.5f,0,.5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case EAST -> -90f;
            case WEST -> 90f;
            case SOUTH -> 180f;
            default -> 0f;
        });
        poses.scale(.0625f,.0625f,.0625f);
        poses.translate(0,LadleStroke.PIVOT,0);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose,sink) -> {
            double dy = eye.y()-LadleStroke.PIVOT, dz = eye.z()-8;
            var local = new SolidView(eye.x()-8, dy, dz);
            gate(s, local, pose, sink);
            if (stroke == LadleStroke.PARKED) {
                new Bowl(local,pose,sink,s.lightCoords).casting(d2 < 27*27);
                return;
            }
            float c = (float) Math.cos(stroke.angle()), sn = (float) Math.sin(stroke.angle());
            int hot = LightCoordsUtil.lightCoordsWithEmission(s.lightCoords,11);
            if (stroke.stream() > 0) {
                /// Rotate the lip with the cup, then let the stream fall vertically onto the fixed sill.
                float z = stroke.nearY()*sn-LadleStroke.MOUTH*c;
                float h = stroke.nearY()*c+LadleStroke.MOUTH*sn;
                float width = stroke.halfWidth();
                float floor = 8.4f-LadleStroke.PIVOT;
                LiquidMesh.solid(local,pose,sink,hot,-width,floor,z-.31f,width,h,z+.04f,FIRE,MELT,DEEP);
                if (d2 < 22*22) {
                    LiquidMesh.solid(local,pose,sink,hot,-width,floor,z-.38f,-width*.37f,h,z-.30f,FIRE,FIRE,DEEP);
                    LiquidMesh.cap(pose,sink,hot,-width,floor+.04f,-4.85f,width,z,MELT);
                }
            }
            var tilted = pose.copy();
            tilted.rotate(Axis.XP,stroke.angle());
            var view = new SolidView(eye.x()-8, dy*c+dz*sn, dz*c-dy*sn);
            var cup = new Bowl(view,tilted,sink,s.lightCoords);
            cup.casting(d2 < 27*27);
            if (stroke.farZ() > -LadleStroke.EDGE) cup.surface(stroke,hot);
        });
        poses.popPose();
    }

    /// The fixed sill and bearing caps stay put as the bowl tips.
    private static void gate(VesselRenderer.State s, SolidView eye, PoseStack.Pose pose, VertexConsumer sink) {
        var end = Port.product(s.outlets);
        float pivot = LadleStroke.PIVOT;
        boolean shut = s.mode == ProcessBuffer.JAMMED;
        if (end.x != 0) {
            float x = end.x * 5.5f;
            LiquidMesh.solid(eye,pose,sink,s.lightCoords,x-.65f,14.31f-pivot,-1.39f,
                    x+.65f,(shut ? 15.35f : 14.71f)-pivot,1.39f,s.pilot);
        } else {
            float y = switch (end) {
                case DOWN -> 2;
                case UP, REAR -> 9.15f;
                default -> 9.28f;
            };
            float z = switch (end) {
                case DOWN -> -7.64f;
                case UP -> 4.46f;
                case REAR -> 5.91f;
                default -> -5.79f;
            };
            float depth = end == Port.DOWN ? .34f : end == Port.UP ? .41f : .59f;
            LiquidMesh.solid(eye,pose,sink,s.lightCoords,-2f,y-pivot-.1f,z-depth,
                    2f,y-pivot+(shut ? .93f : .36f),z+depth,s.pilot);
            /// A full pipe or cauldron can hide the low sill. The paired
            /// trunnion stops rise on the same end only when the pour is locked.
            if (shut) {
                float stop = end.z * .93f;
                for (int side = -1; side <= 1; side += 2) {
                    float x = side * 5.5f;
                    LiquidMesh.solid(eye,pose,sink,s.lightCoords,x-.69f,14.31f-pivot,stop-.57f,
                            x+.69f,15.35f-pivot,stop+.57f,s.pilot);
                }
            }
        }
    }

    private record Bowl(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light) {
        private void plate(float x,float y,float z,float u,float v,float w,int up,int side) {
            LiquidMesh.solid(eye,pose,sink,light,x,y,z,u,v,w,up,side,INK);
        }

        void casting(boolean detail) {
            plate(-4.5f,-.45f,-.45f,-3.4f,.45f,.45f,EDGE,STEEL);
            plate(3.4f,-.45f,-.45f,4.5f,.45f,.45f,EDGE,STEEL);
            plate(-3.4f,-1.5f,-2.75f,3.4f,-1,2.75f,INK,PATINA);
            plate(-3.4f,-1,-2.75f,-2.8f,1,2.75f,GOLD,COPPER);
            plate(2.8f,-1,-2.75f,3.4f,1,2.75f,GOLD,COPPER);
            plate(-2.8f,-1,2.15f,2.8f,1,2.75f,GOLD,COPPER);
            plate(-2.8f,-1,-2.75f,-1.1f,1,-2.15f,GOLD,COPPER);
            plate(1.1f,-1,-2.75f,2.8f,1,-2.15f,GOLD,COPPER);
            plate(-1.1f,-1,-2.75f,1.1f,LadleStroke.LIP,-LadleStroke.EDGE,COPPER,PATINA);
            plate(-1.1f,-.25f,-LadleStroke.MOUTH,1.1f,LadleStroke.LIP,-2.75f,COPPER,PATINA);
            if (detail) {
                plate(-1.4f,-.1f,-LadleStroke.MOUTH,-1.1f,.6f,-2.75f,GOLD,COPPER);
                plate(1.1f,-.1f,-LadleStroke.MOUTH,1.4f,.6f,-2.75f,GOLD,COPPER);
                plate(-3.5f,.15f,-1.35f,-2.8f,1.2f,1.35f,EDGE,STEEL);
                plate(2.8f,.15f,-1.35f,3.5f,1.2f,1.35f,EDGE,STEEL);
            }
        }

        void surface(LadleStroke stroke, int hot) {
            for (int i = 0; i < 4; ++i) {
                boolean rear = i == 1 || i == 2;
                sink.addVertex(pose,i < 2 ? -2.8f : 2.8f,rear ? stroke.farY() : stroke.nearY(),
                                rear ? stroke.farZ() : -LadleStroke.EDGE)
                        .setColor(rear ? DEEP : MELT).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(hot).setNormal(pose,0,1,0);
            }
            if (stroke.stream() > 0) {
                float width = stroke.halfWidth();
                LiquidMesh.cap(pose,sink,hot,-width,stroke.nearY(),-LadleStroke.MOUTH,width,-LadleStroke.EDGE,FIRE);
            }
        }
    }
}
