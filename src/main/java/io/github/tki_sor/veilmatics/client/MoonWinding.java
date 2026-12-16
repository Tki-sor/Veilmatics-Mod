package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import org.joml.Quaternionfc;

/// Five winding packs form a low violet crown. One brass index shoe travels
/// one whole turn when a real cell's energy has gone out through the terminals.
final class MoonWinding {
    private static final int VIOLET = 0xffae8bde, LILAC = 0xffdfcfff, DARK = 0xff493775;
    private static final int GOLD = 0xffffd384, COPPER = 0xffc26b37, BRONZE = 0xff653736;
    private static final int TEAL = 0xff87e1cb, SEA = 0xff198d82;
    private static final int IRON = 0xff688698, STEEL = 0xff273e55, INK = 0xff151e35;
    private static final double COS = Math.cos(Math.TAU / 5), SIN = Math.sin(Math.TAU / 5);
    private static final Quaternionfc STEP = Axis.YP.rotationDegrees(72);
    private MoonWinding() {}

    static void draw(PoseStack.Pose base, VertexConsumer out, HydroKinetics.State s) {
        var eye = s.eye;
        var lens = (s.live ? RunLight.WORK : s.gear > 0 ? RunLight.IDLE : RunLight.OFF).still();
        int light = s.lightCoords, glow = RunLight.IDLE.still().light(light);
        if (s.returnStop != null) lip(eye, base, out, light, s.outlet, s.returnStop);
        if (s.far && s.gear > 0) {
            float width = Math.max(.31f, 11.54f * s.gear / Electrical.CELL_BATCH_J);
            LiquidMesh.solid(eye,base,out,glow,-5.8f,4.71f,-7.68f,-5.8f+width,5.25f,-6.8f,LILAC,VIOLET,DARK);
        } else if (s.gear > 0 && (eye.y() > 4 || eye.z() < -6)) {
            for (int i = 0; i < 5; i++) {
                int batch = Electrical.STORAGE_STEP_J;
                float part = Math.clamp((s.gear - batch*i) / (float)batch,0,1);
                float x = -5.8f + 2.4f*i, width = Math.max(.31f,part*1.94f);
                if (part == 0) continue;
                LiquidMesh.solid(eye,base,out,glow,x,4.71f,-7.68f,x+width,5.25f,-6.8f,
                        LILAC,VIOLET,DARK);
                if (s.close) LiquidMesh.solid(eye,base,out,glow,x,5.24f,-7.24f,x+width,5.32f,-7.0f,
                        0xffffeef4,LILAC,VIOLET);
            }
        }
        if (!s.far) {
            LiquidMesh.solid(eye,base,out,light,-1.8f,3,-1.8f,1.8f,5.1f,1.8f,IRON,STEEL,INK);
            LiquidMesh.solid(eye,base,out,light,-1.4f,5.1f,-1.4f,1.4f,6.4f,1.4f,GOLD,COPPER,BRONZE);
        }
        LiquidMesh.solid(eye,base,out,light,-1.04f,s.far ? 3 : 6.4f,-1.04f,1.04f,6.82f,1.04f,lens);
        var pose = base.copy();
        pose.rotateDegrees(Axis.YP,s.turns * 360);
        double angle = Math.TAU * s.turns, c = Math.cos(angle), t = Math.sin(angle);
        double x = eye.x()*c-eye.z()*t, z = eye.x()*t+eye.z()*c;
        boolean cold = !s.live && s.gear == 0;
        int ceramic = cold ? STEEL : DARK, face = cold ? IRON : VIOLET;
        for (int i = 0; i < 5; i++) {
            boolean index = i == 0;
            if (!index) {
                pose.rotate(STEP);
                double next = x * COS - z * SIN;
                z = x * SIN + z * COS;
                x = next;
            }
            var local = new SolidView(x, eye.y(), z);
            if (s.far) {
                LiquidMesh.solid(local,pose,out,light,-1.29f,3.56f,1,1.29f,5.3f,5.55f,
                        index ? GOLD : face,index ? COPPER : ceramic,INK);
                continue;
            }
            LiquidMesh.solid(local,pose,out,light,-.7f,3.72f,1.55f,.7f,4.78f,5.74f,
                    index ? GOLD : IRON,index ? COPPER : STEEL,INK);
            LiquidMesh.solid(local,pose,out,light,-1.59f,3.56f,3.06f,1.59f,5.3f,5.50f,
                    index ? GOLD : face, index ? COPPER : ceramic, INK);
            int rim = index && s.live ? TEAL : cold ? IRON : LILAC;
            int edge = index && s.live ? SEA : face;
            LiquidMesh.solid(local,pose,out,light,-1.64f,3.83f,5.45f,1.64f,5.51f,5.98f,
                    GOLD,COPPER,BRONZE);
            LiquidMesh.solid(local,pose,out,light,-1.27f,5.28f,3.4f,1.27f,5.60f,4.83f,rim,edge,ceramic);
            if (s.close) {
                LiquidMesh.solid(local,pose,out,light,-1.56f,4.92f,3,1.56f,5.51f,3.36f,
                        GOLD,COPPER,BRONZE);
                LiquidMesh.solid(local,pose,out,light,-1.55f,5.30f,3.74f,-1.24f,5.69f,5.51f,rim,edge,ceramic);
            }
        }
    }

    /// The return can share the inlet barrel. Light the actual rim, not the
    /// rotor: a disabled hopper, missing cell or disconnected load is not a jam.
    private static void lip(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light,
                            Port port, RunLight.Lens lens) {
        switch (port) {
            case FRONT -> LiquidMesh.solid(eye,pose,out,light,-1.92f,4.7f,-7.84f,1.92f,5.25f,-6.8f,lens);
            case REAR -> LiquidMesh.solid(eye,pose,out,light,-1.58f,6.8f,6.78f,1.58f,7.3f,7.97f,lens);
            case LEFT, RIGHT -> {
                float center = port.x * 7.36f;
                LiquidMesh.solid(eye,pose,out,light,center-.56f,6.6f,-1.95f,center+.56f,7.08f,1.95f,lens);
            }
            case UP, DOWN -> {
                float y = port == Port.UP ? 6.4f : 4.56f;
                float z = port == Port.UP ? 5.45f : -5.45f;
                for (int sign = -1; sign <= 1; sign += 2) {
                    float x = sign * 7.26f;
                    LiquidMesh.solid(eye,pose,out,light,x-.61f,y,z-1.41f,x+.61f,6.96f,z+1.41f,lens);
                }
            }
        }
    }
}
