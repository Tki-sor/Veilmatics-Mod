package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.GlassRun;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.SPRITE;
import static io.github.tki_sor.veilmatics.client.LiquidMesh.WHITE;

/// A productive head folds copper around a hollow glass sleeve, rather than
/// spinning another solid spool. The kiln owns timing; the head owns no ticker.
final class GlassWinderWorks {
    static final float SHOULDER = .61f;
    private static final int SIDES = 8;
    private static final float CY = 8.96f, R = 1.16f;
    private static final float[] X = new float[SIDES + 1], Y = new float[SIDES + 1];
    static {
        for (int i = 0; i <= SIDES; i++) {
            double angle = Math.TAU * (i + .5) / SIDES;
            X[i] = (float)Math.cos(angle);
            Y[i] = (float)Math.sin(angle);
        }
    }

    private GlassWinderWorks() {}

    /// With a long annealing chain the leading edge reaches the die later.
    /// Never start forming a tube while its glass is still on an earlier roll.
    static float starts(int rolls) {
        return Math.max(.60f, .24f + .44f * (rolls - 1 + SHOULDER) / Math.max(1, rolls));
    }

    static void submit(VesselRenderer.State s, PoseStack matrices, SubmitNodeCollector draw, Direction out, int light) {
        if (s.formingEnd == null || s.formingHead == null || !out.getAxis().isHorizontal()) return;
        var side = s.formingHead;
        var offset = s.formingEnd.subtract(s.blockPos);
        boolean reduced = WorkshopMotion.reduced();
        float start = starts(GlassRun.rollers(s.recipe));
        float stretch = s.ejecting ? 1 : CellMotion.eased(s.phase,start,.86f);
        float travel = s.ejecting && !reduced ? CellMotion.eased(s.time,0,PowerWindow.TICKS) * 5.2f : 0;
        float neck = -.45f - travel, tip = neck - (1.25f + 5.9f * stretch);
        float wrap = s.ejecting ? 1 : CellMotion.eased(s.phase,start+.02f,.94f);

        matrices.pushPose();
        matrices.translate(offset.getX()*16+8,0,offset.getZ()*16+8);
        // Copper strip belongs to the fitted arm, regardless of the downstream roller turn.
        if (!s.ejecting) draw.submitCustomGeometry(matrices,RenderTypes.entitySolid(SPRITE),
                (pose,sink) -> ribbon(pose,sink,light,side,wrap));
        matrices.rotateDegrees(Axis.YP,switch(out) {
            case EAST -> -90;
            case SOUTH -> 180;
            case WEST -> 90;
            default -> 0;
        });
        draw.submitCustomGeometry(matrices,RenderTypes.entityTranslucentCull(SPRITE),
                (pose,sink) -> sleeve(pose,sink,light,neck,tip));
        draw.submitCustomGeometry(matrices,RenderTypes.entitySolid(SPRITE), (pose,sink) -> {
            collar(pose,sink,light, neck - .27f,Math.max(tip,neck - .91f),wrap);
            if (stretch > .65f) collar(pose,sink,light,tip+.85f,tip+.23f,wrap);
        });
        matrices.popPose();
    }

    private static void ribbon(PoseStack.Pose pose, VertexConsumer sink, int light, Direction side,float t) {
        float sx = side.getStepX() * 11.6f, sz = side.getStepZ() * 11.6f;
        float sy = CY + side.getStepY() * 10.4f;
        float ax = side.getAxis().isVertical() ? .77f : side.getStepZ() * .77f;
        float az = side.getAxis().isVertical() ? 0 : -side.getStepX() * .77f;
        float ex = side.getStepX() * (1.6f - .6f * t);
        float ez = side.getStepZ() * (1.6f - .6f * t);
        float ey = CY + side.getStepY() * 1.6f + .49f * t;
        float dx = ex-sx, dy = ey-sy, dz = ez-sz;
        float nx = -az*dy, ny = az*dx-ax*dz, nz = ax*dy;
        float inverse = 1f/(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
        for (int face = 0; face < 2; face++) {
            float sign = face == 0 ? 1 : -1;
            float width = .64f + t * .22f;
            float a = nx*inverse*sign, b = ny*inverse*sign, c = nz*inverse*sign;
            point(pose,sink,light,0xffbe8055,sx-ax*sign,sy,sz-az*sign,a,b,c);
            point(pose,sink,light,0xffbe8055,sx+ax*sign,sy,sz+az*sign,a,b,c);
            point(pose,sink,light,0xffe2a16b,ex+ax*width*sign,ey,ez+az*width*sign,a,b,c);
            point(pose,sink,light,0xffd08b5a,ex-ax*width*sign,ey,ez-az*width*sign,a,b,c);
        }
    }

    private static void sleeve(PoseStack.Pose p, VertexConsumer v, int light,float from,float to) {
        for (int i=0;i<SIDES;i++) {
            int tint = Y[i]+Y[i+1]>.3f ? 0xa6b4e1d6 : 0x7370aab1;
            wall(p,v,light,tint,R,from,to,i);
            end(p,v,light,0xd0b3e0da,to,R,R-.18f,i);
        }
    }

    private static void collar(PoseStack.Pose p,VertexConsumer v,int light,float from,float to,float wrap) {
        for (int i=0;i<SIDES;i++) {
            if (i>Math.round(wrap*SIDES)) break;
            int c = Y[i]+Y[i+1]>.5f ? 0xffdc9e68 : 0xff9c623e;
            wall(p,v,light,c,R+.14f,from,to,i);
            end(p,v,light,0xffc78a53,to,R+.14f,R-.02f,i);
        }
    }

    private static void wall(PoseStack.Pose p,VertexConsumer v,int l,int c,float r,float from,float to,int i) {
        float nx=(X[i]+X[i+1])*.5f, ny=(Y[i]+Y[i+1])*.5f;
        point(p,v,l,c,X[i]*r,CY+Y[i]*r,from,nx,ny,0);
        point(p,v,l,c,X[i]*r,CY+Y[i]*r,to,nx,ny,0);
        point(p,v,l,c,X[i+1]*r,CY+Y[i+1]*r,to,nx,ny,0);
        point(p,v,l,c,X[i+1]*r,CY+Y[i+1]*r,from,nx,ny,0);
    }

    private static void end(PoseStack.Pose p,VertexConsumer v,int l,int c,float z,float r,float bore,int i) {
        point(p,v,l,c,X[i]*r,CY+Y[i]*r,z,0,0,-1);
        point(p,v,l,c,X[i]*bore,CY+Y[i]*bore,z,0,0,-1);
        point(p,v,l,c,X[i+1]*bore,CY+Y[i+1]*bore,z,0,0,-1);
        point(p,v,l,c,X[i+1]*r,CY+Y[i+1]*r,z,0,0,-1);
    }

    private static void point(PoseStack.Pose p,VertexConsumer v,int light,int color,
                              float x,float y,float z,float a,float b,float c) {
        v.addVertex(p,x,y,z).setColor(color).setUv(WHITE,WHITE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,a,b,c);
    }
}
