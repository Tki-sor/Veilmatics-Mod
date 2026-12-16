package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.Electrical;

/// Five winding packs form a low violet crown. One brass index shoe travels
/// one whole turn when a real cell's energy has gone out through the terminals.
final class MoonWinding {
    private static final int VIOLET = 0xffae8bde, LILAC = 0xffdfcfff, DARK = 0xff493775;
    private static final int GOLD = 0xffffd384, COPPER = 0xffc26b37, BRONZE = 0xff653736;
    private static final int TEAL = 0xff87e1cb, SEA = 0xff198d82;
    private static final int IRON = 0xff688698, STEEL = 0xff273e55, INK = 0xff151e35;
    private MoonWinding() {}

    static void draw(PoseStack.Pose base, VertexConsumer out, HydroKinetics.State s) {
        var eye = s.eye;
        var lens = (s.live ? RunLight.WORK : s.gear > 0 ? RunLight.IDLE : RunLight.OFF).still();
        int light = s.lightCoords, glow = RunLight.IDLE.still().light(light);
        // The five recessed panes are distinct from the four coarse
        // 4 kJ steps on the side. Even the last few joules keep a lit sliver.
        if (eye.y() > 4 || eye.z() < -6) {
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
        // Two copper bearing rings and a central spindle.
        LiquidMesh.solid(eye,base,out,light,-1.8f,3,-1.8f,1.8f,5.1f,1.8f,IRON,STEEL,INK);
        LiquidMesh.solid(eye,base,out,light,-1.4f,5.1f,-1.4f,1.4f,6.4f,1.4f,GOLD,COPPER,BRONZE);
        LiquidMesh.solid(eye,base,out,lens.light(light),-1.04f,6.4f,-1.04f,1.04f,6.82f,1.04f,
                lens.top(),lens.side(),lens.shade());
        var pose = base.copy();
        pose.rotateDegrees(Axis.YP,s.turns * 360);
        for (int i = 0; i < 5; i++) {
            double angle = Math.TAU * (s.turns + i*.2);
            double c = Math.cos(angle), t = Math.sin(angle);
            var local = new SolidView(eye.x()*c-eye.z()*t, eye.y(), eye.x()*t+eye.z()*c);
            boolean index = i == 0;
            LiquidMesh.solid(local,pose,out,light,-.7f,3.72f,1.55f,.7f,4.78f,5.74f,
                    index ? GOLD : IRON,index ? COPPER : STEEL,INK);
            LiquidMesh.solid(local,pose,out,light,-1.59f,3.56f,3.06f,1.59f,5.3f,5.50f,
                    index ? GOLD : VIOLET, index ? COPPER : DARK, INK);
            if (!s.far) {
                LiquidMesh.solid(local,pose,out,light,-1.64f,3.83f,5.45f,1.64f,5.51f,5.98f,
                        GOLD,COPPER,BRONZE);
                LiquidMesh.solid(local,pose,out,light,-1.27f,5.28f,3.4f,1.27f,5.60f,4.83f,
                        index && s.live ? TEAL : LILAC,index && s.live ? SEA : VIOLET,DARK);
            }
            if (s.close) {
                LiquidMesh.solid(local,pose,out,light,-1.56f,4.92f,3,1.56f,5.51f,3.36f,
                        GOLD,COPPER,BRONZE);
                LiquidMesh.solid(local,pose,out,light,-1.55f,5.30f,3.74f,-1.24f,5.69f,5.51f,
                        index && s.live ? TEAL : LILAC,index && s.live ? SEA : VIOLET,DARK);
            }
            pose.rotateDegrees(Axis.YP,72);
        }
    }
}
