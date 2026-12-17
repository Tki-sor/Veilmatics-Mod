package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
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
            else if (detailed) LiquidMesh.solid(eye,pose,out,light,.131f,Math.max(.127f,top-.021f),.131f,.869f,top+.001f,.869f,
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

    /// A paid inlet pulse, in tank coordinates. The lower connector and a
    /// flush valve disturb the free surface without forming a falling jet.
    static void pour(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light, float fill,
                     Port side, float strength, int band, boolean flush) {
        var jet = CellJet.dose(band);
        float age = 1 - strength;
        float top = ReserveGlass.height(fill);
        float lip = side == Port.UP ? .958f : .5f;
        float gap = lip - top;
        boolean falls = !flush && side != Port.DOWN && gap > .04f;
        float reach = falls ? .191f + .31f * gap : .12f;
        if (falls) {
            float r = (.21f + jet.radius()) / 16;
            if (jet.drops() > 0) {
                for (int i = 0; i < jet.drops(); i++) {
                    float t = jet.leading(age, i);
                    if (t <= 0 || t >= 1) continue;
                    float d = .368f - reach * (float) Math.sqrt(t);
                    float x = .5f + d * side.x, z = .5f + d * side.z;
                    float y = lip - gap * t;
                    LiquidMesh.solid(eye, pose, out, light, x-r, Math.max(top,y-1.5f*r), z-r,
                            x+r, Math.min(lip,y+r), z+r, 0xFFAFE2DE, 0xFF58B8CC, 0xFF247AA4);
                }
            } else {
                float tail = jet.trailing(age), lead = jet.leading(age, 0);
                int steps = side == Port.UP ? 1 : 3;
                for (int i = 0; i < steps; i++) {
                    float a = Math.max(tail, (float) i / steps);
                    float b = Math.min(lead, (float) (i+1) / steps);
                    if (a >= b) continue;
                    float start = .368f - reach * a, end = .368f - reach * b;
                    float x0 = .5f + start * side.x, z0 = .5f + start * side.z;
                    float x1 = .5f + end * side.x, z1 = .5f + end * side.z;
                    LiquidMesh.solid(eye, pose, out, light,
                            Math.min(x0,x1)-r, lip-gap*b*b, Math.min(z0,z1)-r,
                            Math.max(x0,x1)+r, lip-gap*a*a, Math.max(z0,z1)+r,
                            0xFFB0E7E4, 0xFF77CBCD, 0xFF247AA4);
                }
            }
        }
        float t = jet.impact(age, !falls);
        if (t <= 0 || t >= 1 || eye.y() <= top) return;
        float d = .368f - reach - .115f*t;
        float x = .5f + side.x*d, z = .5f + side.z*d;
        float width = (.055f + .075f*t) * jet.ripple();
        float crest = (width - .01f) * (1 - t);
        float y = top + .005f;
        for (int sign = -1; sign <= 1; sign += 2) {
            float u = x + sign * width, v = z + sign * width;
            LiquidMesh.cap(pose,out,light,u-.009f,y,z-crest,u+.009f,z+crest,0xFF9FD7D9);
            LiquidMesh.cap(pose,out,light,x-crest,y,v-.009f,x+crest,v+.009f,0xFF9FD7D9);
        }
    }
}
