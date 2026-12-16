package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;

/// Only the moving rotor and working fluids follow the render clock. The pressure
/// vessel, bridge pipe, coil ribs and support frame are part of the chunk mesh.
final class BoilerWorks {
    private static final int BRASS=0xFFF7BD71, OXIDE=0xFFAA5C37, SKY=0xFF88ECF2;
    private static final float WHITE=15.5f/16;
    private BoilerWorks() {}

    static void submit(VesselRenderer.State state, PoseStack poses, SubmitNodeCollector out,
                       CameraRenderState camera) {
        double distance = state.blockPos.distToCenterSqr(camera.pos);
        if (distance > 48 * 48) return;
        boolean close = distance < 23 * 23;
        float angle = switch (state.facing) {
            case NORTH -> 0;
            case WEST -> 90;
            case SOUTH -> 180;
            case EAST -> -90;
            default -> throw new IllegalStateException("Non-horizontal boiler");
        };
        double dx=camera.pos.x-state.blockPos.getX()-.5;
        double dz=camera.pos.z-state.blockPos.getZ()-.5;
        double cross=dx*state.facing.getStepX()+dz*state.facing.getStepZ();

        var eye=SolidView.facing(dx,camera.pos.y-state.blockPos.getY()-.5,dz,
                state.facing.getStepX(),state.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f,0,.5f);
        poses.rotateDegrees(Axis.YP,angle);
        poses.scale(.0625f,.0625f,.0625f);
        poses.translate(-8,0,-8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose,sink) -> {
            var shop = new Boiler(pose, sink, state.lightCoords, eye);
            int light = state.active ? 13 : state.phase>0 ? 6 : 0;
            int hearth = LightCoordsUtil.lightCoordsWithEmission(state.lightCoords,light);
            float spin = state.shaftAngle;
            if (cross > -2.5) shop.end(state,hearth,close,spin,2.86f,-1);
            if (cross <  2.5) shop.end(state,hearth,close,spin,13.14f,1);
            shop.header(state,hearth,close);
        });
        poses.popPose();
    }

    private record Boiler(PoseStack.Pose pose, VertexConsumer out, int light, SolidView eye) {
        private void end(VesselRenderer.State state, int hearth, boolean close, float spin, float center, int sign) {
            var level = Math.clamp(state.level,0f,1f);
            int fire = state.active ? 0xFFFF9A35 : state.phase>0 ? 0xFFAD4921 : 0xFF352B2A;
            int glow = state.active ? 0xFFFFE5A4 : state.phase>0 ? 0xFFD2743C : 0xFF57433D;
            float z=center+sign*.93f;
            box(hearth,9.4f,2.88f,z,14.6f,4.77f,.28f,fire,glow);
            if (close) {
                for (int i=0;i<5;i++) {
                    float x=9.74f+1.04f*i;
                    float h=state.active?.92f+.65f*(float)Math.sin(.6f*state.time+2.9f*i):.5f;
                    box(hearth,x,2.94f,z+sign*.18f,x+.43f,3.02f+h,.17f,glow,glow);
                    box(light,x+.51f,2.7f,z+sign*.28f,x+.74f,5.1f,.32f,0xFF482F28,OXIDE);
                }
            }
            if (level>0) {
                float top=6.04f+level*5.08f;
                box(light,11.35f,6f,z+.78f*-sign,12.65f,top,.76f,0xFF2585A3,SKY);
                box(light,11.3f,Math.max(6f,top-.29f),z+.78f*-sign,12.7f,top+.06f,.84f,0xFF66DBDE,SKY);
                if (state.arrival > 0) {
                    // A short glint crosses the gauge. Keep the meniscus exactly
                    // on the true boiler level, including retained cooling water.
                    float x = 11.4f + (.88f * (1-state.arrival));
                    float width = .13f + .035f * state.band;
                    box(light,x,Math.max(6,top-.24f),z-.33f*sign,x+width,top+.064f,.08f,0xFFE3FFF6,0xFFE3FFF6);
                }
            }
            if (close) {
                for (float x=10.98f;x<13f;x+=1.74f)
                    box(light,x,5.87f,z-.64f*sign,x+.28f,11.29f,.68f,0xFF764634,BRASS);
            }
            wheel(center, spin, close, sign);
        }

        private void header(VesselRenderer.State state,int hearth,boolean close) {
            int colour = switch(state.mode) {
                case ProcessBuffer.RUNNING -> state.cooling?0xFF77EECF:0xFFFFAF46;
                case ProcessBuffer.NO_STOCK -> 0xFFCA4931;
                case ProcessBuffer.DRY -> 0xFF459CCF;
                case ProcessBuffer.PAUSED -> 0xFFE8D6A4;
                default -> 0xFF334349;
            };
            box(hearth,3.2f,14.5f,8.1f,4.8f,14.83f,1.42f,colour,colour);
            if (!close) return;
            // The brass slide is visible from the workshop's top-down camera
            // even when the fire door or turbine face is obscured by a cable.
            float travel = 8 + 1.82f * (float) Math.cos(state.shaftAngle);
            box(light,5.25f,14f,8.06f,10.8f,14.38f,.62f,0xFF526B79,0xFF9BBDC1);
            box(light,travel-.64f,14.01f,8.08f,travel+.64f,14.91f,1.65f,OXIDE,BRASS);
            box(hearth,travel-.19f,14.9f,8.08f,travel+.19f,15.08f,1.42f,colour,colour);
            if (!state.active) return;
            if (state.cooling) {
                float x=5.33f+(state.time%20f)/20f*4.4f;
                box(light,x,13.9f,8.14f,x+.72f,14.14f,1.36f,0xFF42BFAE,SKY);
            } else {
                float t=(state.time%17f)/17f;
                float size=.58f*(1-t);
                float x=12f+t*.63f;
                box(light,x-size,15.25f+t*.61f,6.14f,x+size,15.43f+t*.56f,size*1.4f,
                        0xFFC2D1C8,0xFFE2ECDF);
            }
        }

        private void wheel(float z,float spin,boolean close,int sign) {
            int slices=close?12:8;
            float half=(float)Math.PI/slices;
            float s=(float)Math.sin(half),c=(float)Math.cos(half);
            float sin=(float)Math.sin(spin),cos=(float)Math.cos(spin);
            float sweep=2*s*c,width=c*c-s*s;
            s*=-sign;
            for(int i=0;i<slices;i++) {
                int p=i%3==0?BRASS:OXIDE;
                float ux=cos*c-sin*s,uy=sin*c+cos*s;
                float vx=cos*c+sin*s,vy=sin*c-cos*s;
                strip(z,sign,p,ux,uy,vx,vy,2.67f,3.38f);
                edge(z,sign,cos,sin,ux,uy,vx,vy,3.38f);
                if (i%2==0) {
                    float r=-sign*(close?.109f:.156f);
                    strip(z,sign,i==0?BRASS:0xFF9EAFAF,cos-r*sin,sin+r*cos,cos+r*sin,sin-r*cos,.47f,2.77f);
                }
                float next=cos*width-sin*sweep;
                sin=sin*width+cos*sweep;
                cos=next;
            }
            box(light,3.35f,6.35f,z+sign*.34f,4.65f,7.65f,.66f,BRASS,0xFFFFDDA4);
        }

        private void strip(float z,int sign,int colour,float ax,float ay,float bx,float by,float inner,float outer) {
            float front=z+sign*.42f;
            if (!eye.cap(front,sign)) return;
            emit(ax*inner,ay*inner,front,colour,0,0,sign);
            emit(ax*outer,ay*outer,front,colour,0,0,sign);
            emit(bx*outer,by*outer,front,colour,0,0,sign);
            emit(bx*inner,by*inner,front,colour,0,0,sign);
        }

        private void edge(float z,int sign,float nx,float ny,float ax,float ay,float bx,float by,float radius) {
            if (!eye.barrel(4,7,nx,ny,radius*(nx*ax+ny*ay))) return;
            float front=z+sign*.42f,back=z-sign*.42f;
            emit(ax*radius,ay*radius,front,OXIDE,nx,ny,0);
            emit(ax*radius,ay*radius,back,OXIDE,nx,ny,0);
            emit(bx*radius,by*radius,back,OXIDE,nx,ny,0);
            emit(bx*radius,by*radius,front,OXIDE,nx,ny,0);
        }

        private void emit(float x,float y,float z,int colour,float nx,float ny,float nz) {
            out.addVertex(pose,4+x,7+y,z).setColor(colour).setUv(WHITE,WHITE)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
        }

        private void box(int light,float x0,float y0,float z,float x1,float y1,float d,int colour,int top) {
            LiquidMesh.solid(eye,pose,out,light,x0,y0,z-d/2,x1,y1,z+d/2,top,colour,colour);
        }
    }
}
