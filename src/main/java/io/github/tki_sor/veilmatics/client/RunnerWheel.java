package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock.Stage;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;

/// Split brass buckets on an eight-spoke rim. The scroll below the nozzle
/// spins one turn per bucket, even for many tiny partial deliveries.
final class RunnerWheel {
    private RunnerWheel() {}

    static void draw(PoseStack.Pose fixed, VertexConsumer out, HydroKinetics.State s) {
        int light = s.lightCoords;
        int lamp = s.lamp == Stage.FLOW.ordinal() ? 0xFF68F5CC
                : s.lamp == Stage.SPILL.ordinal() ? 0xFFFFDC77
                : s.lamp == Stage.HOLD.ordinal() || s.lamp == Stage.LOOP.ordinal() ? 0xFFF37651 : 0xFF3F6672;
        var eye = s.eye;
        LiquidMesh.solid(eye, fixed, out, light, -.76f,-.76f,-7.99f, .76f,.76f,-7.93f, lamp,lamp,lamp);
        // Indicator bank is mounted on the outer cheek, away from the turning shaft.
        int lit = s.gear;
        if (s.close) {
            for (int i = 0; i < 8; i++) {
                int ink = i < lit ? (i < 6 ? 0xFFF4A357 : 0xFFFFDF82) : 0xFF334753;
                float y = -4.03f + i * .96f;
                LiquidMesh.solid(eye,fixed,out,light,-6.76f,y,-7.16f,-5.75f,y+.66f,-6.93f,ink,ink,ink);
            }
        } else if (lit > 0)
            LiquidMesh.solid(eye,fixed,out,light,-6.76f,-4,-7.15f,-5.75f,-4+lit*.96f,-6.96f,
                    0xFFFFDD7C,0xFFF4A357,0xFFC7683B);
        if (s.releaseMb > 0) {
            float radius = .23f + .65f * s.releaseMb / HeadDrop.STROKE_MB;
            boolean bypass = s.lamp == Stage.SPILL.ordinal();
            float width = bypass ? .3f : radius;
            float x = -4.16f;
            LiquidMesh.solid(eye,fixed,out,light,x-width,1.65f,-4.88f,x+width,4f,-1.59f,
                    0xFFA6FDE1,0xFF1EBACB,0xFF135F82);
            if (bypass)
                LiquidMesh.solid(eye,fixed,out,light,-5.51f,-5.55f,-6.33f,-4.9f,4f,-5.49f,
                        0xFF9CDDBC,0xFF269AAF,0xFF255C78);
            if (s.close) {
                float t = s.turns * 8;
                float y = 3.87f - 2.3f * (t - (float) Math.floor(t));
                LiquidMesh.solid(eye,fixed,out,light,x-width,y,-4.93f,x+.14f,y+.22f,-4.77f,
                        0xFFA3F9EA,0xFF79EAF2,0xFF1DB0C3);
                LiquidMesh.solid(eye,fixed,out,light,-2.18f,-5.5f,-5.16f,2.9f,-5.1f,-1.68f,
                        0xFF52CDE0,0xFF259DB7,0xFF1A6382);
            }
        }
        var wheel = fixed.copy();
        wheel.rotateDegrees(Axis.ZP, 360 * s.turns);
        int count = s.far ? 4 : 8;
        double phase = 2 * Math.PI * s.turns;
        double sin = Math.sin(phase), cos = Math.cos(phase);
        double x = eye.x()*cos + eye.y()*sin, y = eye.y()*cos - eye.x()*sin;
        for (int i = 0; i < count; i++) {
            var local = new SolidView(x,y,eye.z());
            int brass = i == 0 ? 0xFFFFD477 : 0xFFBE6A39;
            LiquidMesh.solid(local,wheel,out,light,-.52f,1.3f,-4.56f,.52f,4.55f,-1.27f,
                    0xFF9FC9C1,0xFF466F7C,0xFF193042);
            LiquidMesh.solid(local,wheel,out,light,-1.63f,3.87f,-4.85f,1.73f,4.81f,-.84f,
                    0xFFFFCE74,brass,0xFF673528);
            if (s.close) {
                // Scoop lips face the jet; the bright seam travels with each bucket.
                LiquidMesh.solid(local,wheel,out,light,-1.55f,4.81f,-4.75f,-.68f,5.14f,-.96f,
                        0xFFF5C588,0xFFDF8A42,0xFF873F27);
                LiquidMesh.solid(local,wheel,out,light,-.81f,2.45f,-4.81f,.81f,3.86f,-4.15f,
                        0xFF7BCBC4,0xFF257989,0xFF16394D);
            }
            if (i + 1 < count) {
                double next = count == 8 ? (x+y)*.7071067811865476 : y;
                y = count == 8 ? (y-x)*.7071067811865476 : -x;
                x = next;
                wheel.rotateDegrees(Axis.ZP, 360f / count);
            }
        }
    }
}
