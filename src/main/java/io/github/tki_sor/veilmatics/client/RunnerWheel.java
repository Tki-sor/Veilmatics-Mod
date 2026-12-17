package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock.Stage;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;

/// Split brass buckets on an eight-spoke rim. The scroll below the nozzle
/// spins one turn per bucket, even for many tiny partial deliveries.
final class RunnerWheel {
    private RunnerWheel() {}

    static void draw(PoseStack.Pose fixed, VertexConsumer out, HydroKinetics.State s) {
        int light = s.lightCoords;
        var lens = s.waterLens;
        var eye = s.eye;
        // No fixed inlet, outlet, or terminal is baked into the block.
        // Collocated roles share one plate. A crossed water pair has a red stop.
        socket(fixed, out, s, s.inlet, true, s.inlet==s.outlet, s.inlet==s.brush);
        if (s.outlet!=s.inlet) socket(fixed, out, s, s.outlet, false, true, s.outlet==s.brush);
        if (s.brush!=s.inlet && s.brush!=s.outlet)
            socket(fixed, out, s, s.brush, false, false, true);
        // An unassigned front gets a small axle cap, rather than a false outlet.
        if (s.brush!=Port.FRONT && s.outlet!=Port.FRONT && s.inlet!=Port.FRONT) {
            LiquidMesh.solid(eye,fixed,out,light,-1.51f,-1.51f,-7.19f,1.51f,1.51f,-6.79f,
                    0xFFFDC778,0xFFAF5632,0xFF6D3527);
            LiquidMesh.solid(eye,fixed,out,light,-.91f,-.91f,-7.37f,.91f,.91f,-7.13f,
                    0xFF607985,0xFF1C3542,0xFF0B1823);
        }
        // The stationary flag is visible even if the axle is occupied by a cable.
        LiquidMesh.solid(eye,fixed,out,lens.light(light),-.82f,-6.28f,-7.12f,.82f,-5.44f,-6.85f,
                lens.top(),lens.side(),lens.shade());
        // Indicator bank is mounted on the outer cheek, away from the turning shaft.
        int lit = s.gear;
        if (eye.y() > 7.47) {
            // The nozzle cover hides the front bank from the workshop camera.
            // Its raised cheek clears even an upward-facing pipe or cable.
            LiquidMesh.cap(fixed,out,lens.light(light),-5.22f,7.47f,-4.16f,-3.38f,-3.04f,lens.top());
            float split = .65f - lit*.41f;
            if (lit < 8) LiquidMesh.cap(fixed,out,light,-5.22f,7.47f,-2.63f,-3.38f,split,0xff273d47);
            if (lit > 0) LiquidMesh.cap(fixed,out,light,-5.22f,7.47f,split,-3.38f,.65f,
                    lit == 8 ? RunLight.FULL.still().top() : 0xffc98a51);
        }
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
            LiquidMesh.solid(local,wheel,out,light,-1.31f,3.67f,-4.85f,1.42f,4.81f,-.84f,
                    0xFFFFCE74,brass,0xFF673528);
            if (s.close) {
                // Scoop lips face the jet; the bright seam travels with each bucket.
                LiquidMesh.solid(local,wheel,out,light,-.93f,3.96f,-4.99f,.94f,4.31f,-4.82f,
                        0xFF794231,0xFF522B25,0xFF401E17);
                if (i == 0)
                    LiquidMesh.solid(local,wheel,out,light,-.37f,3.86f,-5.06f,.38f,4.55f,-4.9f,
                            0xFFFFEC9F,0xFFFFDF85,0xFF894530);
                LiquidMesh.solid(local,wheel,out,light,-1.29f,4.81f,-4.75f,-.41f,5.06f,-.96f,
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

    private static void socket(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                               Port face, boolean inlet, boolean spout, boolean power) {
        boolean water = inlet || spout;
        int rim = inlet && spout ? 0xFFF26646 : inlet ? 0xFF65D7DB : spout ? 0xFFB1F6D6 : 0xFFFFBB54;
        int side = inlet && spout ? 0xFF813B2F : inlet ? 0xFF257C94 : spout ? 0xFF2A966F : 0xFFCE6A39;
        if (spout && s.runnerStop) {
            rim = s.waterLens.top();
            side = s.waterLens.side();
        }
        float flange = water ? 2.81f : 2.27f;
        float throat = water ? 2.14f : 1.57f;
        float base = face.y < 0 ? 6.95f : face.x < 0 ? 7.28f : 6.08f;
        // The bottom shoe has a recessed centre between its two steel feet.
        // Leave a hairline at every outer plane to avoid a coplanar contact.
        pad(pose,sink,s,face,-flange,-flange,base,flange,flange,7.53f,
                0xFFFFBB6D,0xFFB9643D,0xFF552820);
        pad(pose,sink,s,face,-throat,-throat,7.51f,throat,throat,7.98f,
                0xFF8499A1,0xFF2D4554,0xFF192C38);
        if (power && s.directHead) {
            // A copper gland, steel square drive and one locking key replace the exposed brush.
            pad(pose,sink,s,face,-2.05f,-2.05f,7.50f,2.05f,2.05f,7.88f,0xffbd7948,0xff805039,0xff49332b);
            pad(pose,sink,s,face,-1.4f,-1.4f,7.86f,1.4f,1.4f,8.13f,0xffaab8af,0xff61747a,0xff2c444a);
            if(!s.far) pad(pose,sink,s,face,.25f,1.26f,7.85f,.88f,1.69f,8.08f,0xffda9b5a,0xff875937,0xff453126);
        }
        if (s.far) return;
        float border = throat+.2f;
        // One continuous blue witness line for admission; two pale green
        // strokes separated down the middle for water leaving the machine.
        if (spout) {
            for (int sign = -1; sign<=1; sign+=2) {
                float x = sign * 1.29f;
                pad(pose,sink,s,face,x-.86f,border,7.48f,x+.86f,flange,7.84f,rim,side,side);
            }
        } else pad(pose,sink,s,face,-throat,border,7.48f,throat,flange,7.84f,rim,side,side);
        if (power && !s.directHead) {
            // A copper pair can also identify a shared electrical position.
            for (int sign = -1; sign<=1; sign+=2) {
                float x = sign * .72f;
                pad(pose,sink,s,face,x-.26f,water?-flange:-1.09f,water?7.49f:7.96f,
                        x+.26f,water?-border:1.08f,7.995f,0xFFFFD88F,0xFFDE8045,0xFF6D3C21);
            }
        } else if (!power && s.close) {
            int ink = s.releaseMb > 0 ? 0xFF36B7BD : 0xFF0D222F;
            pad(pose,sink,s,face,-1.48f,-1.48f,7.97f,1.48f,1.48f,7.995f,ink,ink,ink);
        }
    }

    static void pad(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s, Port face,
                            float u0,float v0,float n0,float u1,float v1,float n1,int top,int wall,int base) {
        float lo = face.x + face.y + face.z > 0 ? n0 : -n1;
        float hi = face.x + face.y + face.z > 0 ? n1 : -n0;
        if (face.y!=0) LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,u0,lo,v0,u1,hi,v1,top,wall,base);
        else if (face.x!=0) LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,lo,v0,u0,hi,v1,u1,top,wall,base);
        else LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,u0,v0,lo,u1,v1,hi,top,wall,base);
    }
}
