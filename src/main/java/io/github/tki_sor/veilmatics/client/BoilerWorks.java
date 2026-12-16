package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;

/// Only the moving rotor and working fluids follow the render clock. The pressure
/// vessel, elbow, rotor casing and support frame are part of the chunk mesh.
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
            int warmth = state.firing > 0 ? Math.round(18 * state.firing
                    + 3 * state.flicker * (float) Math.sin(.32f * state.time)) : 0;
            int emission = state.firing > 0 ? 10 + warmth / 6 : state.phase > 0 ? 4 : 0;
            int hearth = LightCoordsUtil.lightCoordsWithEmission(state.lightCoords, emission);
            var shop = new Boiler(pose, sink, state.lightCoords, eye);
            float spin = state.shaftAngle;
            if (cross > -2.5) shop.end(state, hearth, warmth, close, spin, 2.86f, -1);
            if (cross <  2.5) shop.end(state, hearth, warmth, close, spin, 13.14f, 1);
            shop.header(state, close);
        });
        poses.popPose();
    }

    private record Boiler(PoseStack.Pose pose, VertexConsumer out, int light, SolidView eye) {
        private void end(VesselRenderer.State state, int hearth, int warmth, boolean close,
                         float spin, float center, int sign) {
            var level = Math.clamp(state.level,0f,1f);
            // One restrained warm ramp shared by both doors. Stored steam
            // is a steady ember, never a moving flame or a running light.
            int fire = state.firing > 0 ? 0xFFE07528 + 0x010201 * warmth : state.phase>0 ? 0xFF883F26 : 0xFF352B2A;
            int glow = state.firing > 0 ? 0xFFFCBD68 + 0x000203 * warmth : state.phase>0 ? 0xFFB55A33 : 0xFF57433D;
            float z=center+sign*.93f;
            box(hearth,9.4f,2.88f,z,14.6f,4.77f,.28f,fire,glow);
            if (close) {
                for (int i=0;i<5;i++) {
                    float x=9.74f+1.04f*i;
                    float h = .46f + .56f * state.firing;
                    if (state.flicker > 0) h += .39f * state.flicker * (float) Math.sin(.48f * state.time + 2.9f * i);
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

        private void header(VesselRenderer.State state, boolean close) {
            var lens = state.pilot;
            int lit = lens.light(light);
            box(lit,13.03f,13.62f,6.25f,13.88f,14.03f,.88f,lens.side(),lens.top());
            if (eye.y() > 10.66f) {
                /// The header can hide its own window. Catch the same light below
                /// the travelling fins so it remains visible from either catwalk.
                if (state.active) LiquidMesh.cap(pose,out,lit,2.24f,9.2f,4.74f,5.76f,7.62f,lens.side());
                if (close) throughGrate(state.shaftAngle);
            }
            if (!state.vent) return;
            float t = state.time % 48f;
            if (t >= 6) return;
            t /= 6;
            float size = .14f + t * .18f;
            float x = 13.49f + t * .48f;
            box(light,x-size,14.09f+1.50f*t,6.25f,x+size,14.50f+1.32f*t,size*1.85f,
                    0xFFBECECE,0xFFE4ECE9);
        }

        /// The grille exposes only the top of the same horizontal shaft as
        /// the flywheel. Clip the fins to its aperture, not a second clock.
        private void throughGrate(float spin) {
            float pitch = (float)Math.PI / 4;
            float phase = -(spin % pitch);
            if (phase < 0) phase += pitch;
            for (int i=-1;i<=0;i++) {
                float a = phase + i * pitch;
                float lo = Math.max(-.54f,a-.089f);
                float hi = Math.min( .54f,a+.089f);
                if (lo >= hi) continue;
                float x0 = 3.2f*(float)Math.sin(lo), y0 = 3.2f*(float)Math.cos(lo);
                float x1 = 3.2f*(float)Math.sin(hi), y1 = 3.2f*(float)Math.cos(hi);
                float nx = (x0+x1)/6.4f, ny = (y0+y1)/6.4f;
                emit(x0,y0,4.71f,OXIDE,nx,ny,0);
                emit(x0,y0,7.65f,OXIDE,nx,ny,0);
                emit(x1,y1,7.65f,BRASS,nx,ny,0);
                emit(x1,y1,4.71f,BRASS,nx,ny,0);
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
