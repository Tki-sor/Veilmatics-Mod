package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.texture.OverlayTexture;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import static io.github.tki_sor.veilmatics.client.PumpJack.*;

/// A positive displacement head under a single pane. The bronze driver turns
/// one revolution per delivered bucket, the steel idler half a tooth out of phase.
/// Fluid is carried outside the pair, not drawn through the mesh of both gears.
final class RelayWorks {
    static final float LEFT = 5.15f, RIGHT = 10.85f;
    static final float ROOT = 2.43f, TIP = 3.10f;
    static final float DECK = 9.12f, FACE = 10.91f;
    static final int TEETH = 8;
    private static final int ICE = 0xffa9fbff, SEA = 0xff35aac7, DEEP = 0xff16657f;
    private static final Ridge[] PROFILE = outline();

    private RelayWorks() {}

    record Ridge(float x, float z, float nx, float nz, float centre) {}

    private static Ridge[] outline() {
        float[] knots = {-14.75f,-6.25f,6.25f,14.75f};
        int n = TEETH * knots.length;
        var x = new float[n];
        var z = new float[n];
        var result = new Ridge[n];
        for (int i = 0; i < n; i++) {
            double theta = Math.toRadians((i/4)*360.0/TEETH + knots[i%4]);
            double radius = i%4 == 0 || i%4 == 3 ? ROOT : TIP;
            x[i] = (float)(radius*Math.cos(theta));
            z[i] = (float)(radius*Math.sin(theta));
        }
        for (int i = 0; i < n; i++) {
            int j = (i+1)%n;
            float dx = x[j]-x[i], dz = z[j]-z[i];
            float norm = (float)Math.sqrt(dx*dx + dz*dz);
            result[i] = new Ridge(x[i],z[i],dz/norm,-dx/norm,(x[i]*dz-z[i]*dx)/norm);
        }
        return result;
    }

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        int light = s.lightCoords;
        var eye = s.eye;

        // Keep the selector readable even when there is no power. Only the
        // little glass behind the gears and the obstructed coupling can light.
        float x = 4.74f + s.gear * 2.36f;
        solid(eye,pose,sink,light,x,12.02f,2.03f,x+1.79f,12.41f,3.43f,HONEY,BRASS,CORK);
        if (s.close) cap(pose,sink,light,x+.2f,12.44f,2.18f,x+.5f,3.28f,MINT);
        var lens = s.waterLens;
        solid(eye,pose,sink,lens.light(light),6.58f,11.99f,13.46f,9.42f,12.43f,14.11f,
                lens.top(),lens.side(),lens.shade());
        if (s.close) {
            if (s.inlet != s.outlet) badge(pose,sink,s,s.inlet,false);
            badge(pose,sink,s,s.outlet,true);
        }
        if (eye.y() < DECK) return;
        if (s.releaseMb > 0) {
            // The relay has no storage. This water lives only during a paid stroke.
            float wet = Math.clamp(s.releaseMb/500f,.035f,1f);
            float floor = 9.26f + .97f*wet;
            cap(pose,sink,light,2.01f,floor,3.88f,13.99f,12.12f,wet >= .5f ? SEA : DEEP);
            float pulse = (1-s.discharge)*6.38f;
            float z = 10.64f - pulse;
            float w = .21f + .57f*wet;
            cap(pose,sink,light,2.16f,floor+.02f,z,2.16f+w,z+1.18f,ICE);
            cap(pose,sink,light,13.84f-w,floor+.02f,z,13.84f,z+1.18f,ICE);
        }
        gear(pose,sink,s,LEFT,s.turns,true);
        gear(pose,sink,s,RIGHT,.5f/TEETH-s.turns,false);
    }

    private static void badge(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                              Port port, boolean out) {
        int colour = out ? HONEY : ICE;
        float x = 8 + port.x*6.43f;
        float z = 8 + port.z*6.44f;
        if (port.y != 0) {
            // The flag is on the rim, not on the aperture of a vertical socket.
            z = port.y > 0 ? 12.55f : 3.53f;
            x = out ? 11.3f : 4.71f;
        }
        float dx = port.x != 0 ? .45f : .95f;
        float dz = port.z != 0 || port.y != 0 ? .38f : .93f;
        // A too-long suction run is an inlet fault, not a blocked delivery.
        boolean blocked = s.lamp == ProcessBuffer.JAMMED && out != s.inletStop;
        var lens = s.waterLens;
        int light = blocked ? lens.light(s.lightCoords) : s.lightCoords;
        solid(s.eye,pose,sink,light,x-dx,11.36f,z-dz,x+dx,blocked ? 12.87f : 12.38f,z+dz,
                blocked ? lens.top() : colour,blocked ? lens.side() : out ? BRASS : SEA,INK);
    }

    private static void gear(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                             float axis, float turn, boolean driven) {
        var wheel = pose.copy();
        wheel.translate(axis,0,8);
        wheel.rotateDegrees(Axis.YP,-360 * turn);
        int l = s.lightCoords;
        int edge = driven ? HONEY : MINT;
        int brass = driven ? BRASS : CHROME;
        int wall = driven ? CORK : LEAD;
        double theta = turn*Math.TAU;
        double dx = s.eye.x()-axis, dz = s.eye.z()-8;
        double u = dx*Math.cos(theta)+dz*Math.sin(theta);
        double v = dz*Math.cos(theta)-dx*Math.sin(theta);
        if (!s.far) {
            for (int i = 0; i < PROFILE.length; i++) {
                var a = PROFILE[i];
                var b = PROFILE[(i+1)%PROFILE.length];
                int colour = i < 3 || i%4 == 1 ? edge : brass;
                vertex(wheel,sink,l,a.x*.34f,FACE,a.z*.34f,colour,0,1,0);
                vertex(wheel,sink,l,b.x*.34f,FACE,b.z*.34f,colour,0,1,0);
                vertex(wheel,sink,l,b.x,FACE,b.z,colour,0,1,0);
                vertex(wheel,sink,l,a.x,FACE,a.z,colour,0,1,0);
                if (u*a.nx+v*a.nz <= a.centre) continue;
                vertex(wheel,sink,l,a.x,DECK,a.z,wall,a.nx,0,a.nz);
                vertex(wheel,sink,l,a.x,FACE,a.z,wall,a.nx,0,a.nz);
                vertex(wheel,sink,l,b.x,FACE,b.z,wall,a.nx,0,a.nz);
                vertex(wheel,sink,l,b.x,DECK,b.z,wall,a.nx,0,a.nz);
            }
            if (s.close) {
                cap(wheel,sink,l,1.22f,FACE+.017f,-.29f,2.32f,.29f,INK);
                cap(wheel,sink,l,-1.92f,FACE+.018f,-.27f,-1.38f,.27f,wall);
            }
        } else {
            cap(wheel,sink,l,-1.92f,FACE,-1.92f,1.92f,1.92f,brass);
        }
        var local = new SolidView(u, s.eye.y(), v);
        solid(local,wheel,sink,l,-1.13f,FACE-1,-1.13f,1.13f,11.14f,1.13f,INK,wall,INK);
        solid(local,wheel,sink,l,-.85f,11.14f,-.85f,.85f,11.32f,.85f,edge,brass,INK);
    }

    private static void vertex(PoseStack.Pose p, VertexConsumer sink, int l, float x, float y, float z,
                               int colour, float nx, float ny, float nz) {
        sink.addVertex(p,x,y,z).setColor(colour).setUv(WHITE,WHITE).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(l).setNormal(p,nx,ny,nz);
    }
}
