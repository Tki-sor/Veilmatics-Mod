package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.TimberMillBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// Four thin kerfs divide a moving billet into five strips. The saw shaft and
/// the drying feed stop at the same point as the server's last paid stroke.
final class TimberWorks {
    private static final Port[] PORTS = Port.values();
    private static final int[] OAK = {
            0xffbc9259, 0xff8a603e, 0xffe5c986, 0xffbf8457, 0xffca7744,
            0xff694733, 0xff873d39, 0xffe8aaa0, 0xffd3c8bb
    };
    private static final int[] BARK = {
            0xff765237, 0xff503927, 0xffb0aa8c, 0xff6c5433, 0xff76543c,
            0xff39251c, 0xff5a2e27, 0xff683343, 0xff726b65
    };
    private TimberWorks() {}

    static float phase(ProcessBuffer machine, VesselRenderer.State s) {
        float end=s.ejecting ? 1 : Math.min(1f,(float)machine.joules() / TimberMillBlock.WORK_J);
        if (!s.active || WorkshopMotion.reduced()) return end;
        float start=Math.clamp(machine.assemblyTicks() * .01f, 0, end);
        return start+(end-start)*s.time/PowerWindow.TICKS;
    }

    static void submit(VesselRenderer.State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        if (range > 56 * 56) return;
        boolean close = range < 21 * 21;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        p.pushPose();
        p.translate(.5f, 0, .5f);
        p.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        p.scale(.0625f,.0625f,.0625f);
        p.translate(-8,0,-8);
        out.submitCustomGeometry(p,RenderTypes.entitySolid(LiquidMesh.SPRITE),(pose,sink)->{
            int light=s.lightCoords;
            solid(eye,pose,sink,light,.62f,10,1.7f,2.35f,10.18f,3.8f,s.pilot);
            if (s.level>0) solid(eye,pose,sink,light, .18f,5.3f,10.6f,2.53f,5.5f+1.8f*s.level,14.4f,
                    0xff88d3ce,0xff478c99,0xff285465);
            solid(eye,pose,sink,light,2.91f,9.78f,7.6f,13.09f,10.6f,8.4f,0xffcc8b52,0xff835437,0xff5f3931);
            if (!close) {
                for (int n=0;n<4;n++) {
                    float x=5.85f+n*1.44f;
                    solid(eye,pose,sink,light,x-.21f,7.5f,5.5f,x+.21f,12.9f,10.5f,0xffb9c4bc,0xff76949c,0xff4c6269);
                }
                return;
            }
            rotor(s,pose,sink,eye);
            if (s.mode != ProcessBuffer.NO_STOCK && s.mode != ProcessBuffer.PAUSED
                    && s.mode != ProcessBuffer.IDLE && (s.active || s.phase>0f))
                carriage(s,pose,sink,eye);
        });
        p.popPose();
    }

    private static void rotor(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink, SolidView view) {
        float degrees = WorkshopMotion.reduced()?0:-1080*s.phase;
        var eye = view.relativeTo(8,10.2f,8).pitched(degrees);
        var arbor = pose.copy();
        arbor.translate(8,10.2f,8);
        if (degrees!=0) arbor.rotate(Axis.XP,(float)Math.toRadians(degrees));
        int light=s.lightCoords;
        for (int n=0;n<4;n++) {
            float x=(n-1.5f)*1.44f;
            solid(eye,arbor,sink,light,x-.16f,-2.84f,-1.37f,x+.16f,2.84f,1.37f,
                    0xffc7d1c9,0xff91abb0,0xff708e97);
            solid(eye,arbor,sink,light,x-.17f,-1.37f,-2.84f,x+.17f,1.37f,2.84f,
                    0xffc6d2cb,0xffa2b6b8,0xff72888d);
            solid(eye,arbor,sink,light,x-.18f,-2.18f,-2.18f,x+.18f,2.18f,2.18f,
                    0xff95a8aa,0xff778e93,0xff536d78);
            solid(eye,arbor,sink,light,x-.23f,1.26f,-.4f,x+.23f,2.55f,.4f,0xffd4954b,0xffaf6b32,0xff805035);
            solid(eye,arbor,sink,light,x-.22f,-.84f,-.84f,x+.22f,.84f,.84f,0xffc47b43,0xff885435,0xff533633);
        }
    }

    private static float ramp(float x,float lo,float hi) { return Math.clamp((x-lo)/(hi-lo),0f,1f); }

    private static void carriage(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer v, SolidView eye) {
        int light=s.lightCoords;
        float t=s.phase;
        int index=Math.clamp(TimberMillBlock.colorIndex(s.recipe),0,OAK.length-1);
        int face=OAK[index],bark=BARK[index];
        var feed=(s.recipe >>> 8) == 0 ? Port.REAR : PORTS[Math.clamp((s.recipe >>> 8) - 1, 0, PORTS.length - 1)];
        float entry=1-ramp(t,0,.27f);
        float tCut=ramp(t,.22f,.72f);
        float x=8+4*entry*feed.x, z=8+5*entry*feed.z, y=6.58f+entry*feed.y*3;
        float end=3.8f-7.6f*tCut;
        if (tCut<1) {
            solid(eye,pose,v,light,x-3.7f,y,z-end,x+3.7f,y+2.87f,z+3.8f,bark,face,bark);
            if(tCut<.92f) solid(eye,pose,v,light,x-2.6f,y+2.87f,z-end,x+2.6f,y+3.22f,z+3.8f,
                    face,bark,bark);
        }
        var outlet=Port.product(s.outlets);
        float go=ramp(t,.72f,1);
        if (tCut>0) for (int n=0;n<5;n++) {
            float dx=8+(n-2)*(1.44f+.18f*go)+outlet.x*go*5;
            float dy=6.58f+outlet.y*go*3;
            float dz=8+outlet.z*go*5;
            solid(eye,pose,v,light,dx-.61f,dy,dz-3.8f,dx+.61f,dy+2.61f,dz-end,face,face,bark);
        }
        int paper=TimberMillBlock.sheets(TimberMillBlock.screens(s.recipe));
        if (paper==0) return;
        if (t>.25f && t<.7f) for (int i=0;i<3;i++) {
            float u=(t*5+i/3f)%1;
            float xx=7.25f+i*.74f, yy=11+4*u;
            solid(eye,pose,v,light,xx,yy,7.39f,xx+.42f,yy+.37f,7.92f,0xffd59d59,0xffad7243,0xff88532c);
        }
        if (t<.68f) return;
        var chute=Port.residue(s.outlets);
        float release=ramp(t,.7f,1);
        float cx=8+6.15f*release*chute.x;
        float cy=13.38f-release*4.55f+release*chute.y*4;
        float cz=8+6.15f*release*chute.z;
        for(int i=0;i<paper;i++) {
            float drift=.32f*i;
            solid(eye,pose,v,light,cx-1.6f+drift,cy+drift,cz-1.21f+drift,cx+1.6f+drift,cy+.14f+drift,
                    cz+1.21f+drift,0xfff1e3c4,0xffc2aa7b,0xff8d7754);
        }
    }
}
