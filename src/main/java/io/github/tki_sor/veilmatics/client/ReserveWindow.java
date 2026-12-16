package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;

/// A cut-glass lid exposes the actual waterline from above. The four amber
/// marker strips are a dry gauge, never a solid plate across the tank.
final class ReserveWindow {
    private ReserveWindow() {}

    static void draw(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light,
                     float fill, float mark, boolean detailed, boolean joined) {
        if (fill > 0) {
            float top = ReserveGlass.height(fill);
            LiquidMesh.solid(eye,pose,out,light,.134f,.127f,.134f,.866f,top,.866f,
                    0xFF4AA4BB,0xFF246E98,0xFF1B4768);
            if (joined) TowerWindow.throat(eye,pose,out,light,top);
            else LiquidMesh.solid(eye,pose,out,light,.131f,Math.max(.127f,top-.021f),.131f,.869f,top+.001f,.869f,
                    0xFF79C2CE,0xFF54ABBD,0xFF247AA4);
            if (!joined && detailed && eye.y()>top) {
                // A still surface has a brighter wet edge, not an idle flow animation.
                LiquidMesh.cap(pose,out,light,.16f,top+.002f,.16f,.84f,.84f,0xFF489DB7);
                LiquidMesh.cap(pose,out,light,.231f,top+.003f,.273f,.41f,.30f,0xFF8BCCD4);
                LiquidMesh.cap(pose,out,light,.44f,top+.003f,.273f,.48f,.30f,0xFFBBE1DF);
            }
        }
        if (mark <= 0) return;
        float y = ReserveGlass.height(mark);
        for (int rim = 0; rim < 2; rim++) {
            float start = rim == 0 ? .111f : .875f;
            LiquidMesh.solid(eye,pose,out,light,start,y-.010f,.173f,start+.014f,y+.010f,.827f,
                    0xFFE7BC80,0xFFCE8549,0xFF9C5237);
            LiquidMesh.solid(eye,pose,out,light,.173f,y-.010f,start,.827f,y+.010f,start+.014f,
                    0xFFE7BC80,0xFFCE8549,0xFF9C5237);
        }
    }
}
