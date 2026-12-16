package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.WeirBlock.Stage;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;

/// Open meter flumes below independent brass sluices. The coloured flow
/// only exists for the observed receipts, not an untied client timer.
final class WeirWorks {
    private static final int TEAL = 0xFF60DECB, GREEN = 0xFF1B8885;
    private static final int BRONZE = 0xFFC16737, GOLD = 0xFFFFCA72;
    private static final int TOP = 0xFF91AFB0, STEEL = 0xFF365066, DARK = 0xFF192837;
    private static final int FOAM = 0xFF9BF7DE, TIDE = 0xFF2899C1, DEEP = 0xFF165C95;

    private WeirWorks() {}

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        // All three couplers follow the assigned faces. A duplicated role
        // gets one blocked plate rather than coplanar surfaces.
        var stage = Stage.decode(s.lamp);
        boolean feed = s.inlet == s.outlet || s.inlet == s.brush;
        boolean pair = s.outlet == s.brush;
        var lens = s.waterLens;
        gland(pose,sink,s,s.inlet,feed ? lens.top() : TOP,feed ? lens.side() : STEEL);
        if (s.inlet != s.outlet) gland(pose,sink,s,s.outlet,pair ? lens.top() : TEAL,pair ? lens.side() : GREEN);
        if (s.inlet != s.brush && !pair) gland(pose,sink,s,s.brush,GOLD,BRONZE);
        int light = lens.light(s.lightCoords);
        if (s.inlet == Port.FRONT || s.outlet == Port.FRONT || s.brush == Port.FRONT) {
            // The front fitting covers the scale. Put its rider on the clear crown.
            float x = -1.56f + s.gear*.8f;
            LiquidMesh.solid(s.eye,pose,sink,light,x,5.19f,-6.23f,x+.72f,5.55f,-4.67f,
                    lens.top(),lens.side(),lens.shade());
        } else {
            float position = -3.07f + s.gear*1.55f;
            LiquidMesh.solid(s.eye,pose,sink,light,-1.56f,position,-7.51f,1.56f,position+.73f,-7.11f,
                    lens.top(),lens.side(),lens.shade());
        }
        // A long line or a return path has no branch identity in the receipt.
        // Only flag a shutter when the server identified that outlet.
        boolean both = stage == Stage.FULL || stage == Stage.OUTLET || stage == Stage.CROSS && (pair || !feed);
        arm(pose,sink,s,true,s.releaseMb,both || stage == Stage.CROSS && s.inlet == s.outlet);
        arm(pose,sink,s,false,s.ore,both || stage == Stage.CROSS && s.inlet == s.brush);
    }

    private static void gland(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                              Port port, int light, int edge) {
        // The vertical seat and both adjustable branch ports terminate
        // inside the block; the neighbouring collar owns the other side.
        float start = port.y < 0 ? 6.1f : port.y > 0 ? 6.65f : 5.82f;
        if (port.z < 0) {
            // A short throat on the post reaches the collar without intersecting either gate.
            RunnerWheel.pad(pose,sink,s,port,-1.32f,-2.28f,6.8f,1.32f,2.28f,7.63f,TOP,STEEL,DARK);
            start = 7.58f;
        }
        RunnerWheel.pad(pose,sink,s,port,-2.58f,-2.58f,start,2.58f,2.58f,7.79f,light,edge,DARK);
        if (s.far) return;
        RunnerWheel.pad(pose,sink,s,port,-2.02f,-2.02f,7.76f,2.02f,2.02f,7.98f,TOP,STEEL,DARK);
        if (s.close) RunnerWheel.pad(pose,sink,s,port,-1.47f,-1.47f,7.97f,1.47f,1.47f,7.993f,DARK,DARK,DARK);
    }

    private static void arm(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                            boolean main, int amount, boolean blocked) {
        int sign = main ? 1 : -1;
        float aperture = (float)Math.sqrt(amount / (double)HeadDrop.STROKE_MB);
        float gate = 2.65f * sign;
        float lo = gate-.46f, hi = gate+.46f;
        float lift = -2.72f + aperture*2.87f;
        int top = main ? TEAL : GOLD, wall = main ? GREEN : BRONZE;
        LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,lo,lift,-4.12f,hi,lift+3.86f,1.06f,TOP,STEEL,DARK);
        LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,lo-.19f,lift+3.86f,-4.24f,hi+.19f,lift+4.48f,1.18f,top,wall,DARK);
        if (s.close) {
            // A short bright pin runs in the dry part of each shutter.
            LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,lo+.28f,lift+.15f,-4.27f,hi-.28f,lift+3.81f,-4.1f,top,wall,DARK);
        }
        if (blocked) {
            var lens = s.waterLens;
            LiquidMesh.solid(s.eye,pose,sink,lens.light(s.lightCoords),lo-.12f,lift+4.48f,-3.52f,
                    hi+.12f,lift+5.18f,-.76f,lens.top(),lens.side(),lens.shade());
        } else if (s.close) {
            LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,lo+.19f,lift+4.48f,-2.74f,hi-.19f,lift+5.03f,-1.05f,TOP,STEEL,DARK);
        }
        if (amount <= 0) return;
        float left = main ? .62f : -6.89f;
        float right = main ? 6.89f : -.62f;
        float level = -2.7f + aperture*1.93f;
        LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,left,-2.76f,-4.94f,right,level,.43f,
                0xFF4ECBDC,TIDE,DEEP);
        if (s.far) return;
        float neck = 1.6f*sign;
        LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,neck-.51f,level,-4.02f,neck+.51f,1.52f,-1.15f,FOAM,TIDE,DEEP);
        if (s.close) {
            // Two whitecaps follow the material as the 10-tick packet passes.
            float run = 2*s.turns;
            float phase = run-(int)run;
            float x = sign*(3.54f+2.72f*phase);
            LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,x-.43f,level,-4.89f,x+.43f,level+.1f,-3.12f,FOAM,FOAM,TIDE);
            float z = -4.92f+3.3f*phase;
            LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,neck-.44f,level,z,neck+.48f,level+.12f,z+.32f,FOAM,FOAM,TIDE);
        }
    }
}
