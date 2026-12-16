package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// A slotted yoke and a bottom-driven, double gland piston. All dimensions use
/// the north-facing housing, in sixteenths. There is no free-running client motor.
final class PumpJack {
    static final float X = 5.22f, Y = 10.12f, THROW = 1.67f;
    static final float RAD = 4.05f, RIM = 1.673f;
    static final int STORM = 0xff283945, INK = 0xff17232c, LEAD = 0xff3f5a66;
    static final int BRASS = 0xffd68242, HONEY = 0xffffcf77, CORK = 0xff783925;
    static final int MINT = 0xffc8dfd6, CHROME = 0xff819f9e;

    private PumpJack() {}

    /// The pin circles; only its height is transmitted to the vertical slide.
    /// Pressure belongs to the ratchet beside it, never to a fictitious water tank.
    record Crank(float x, float y, float shoe) {
        static Crank at(float turns) {
            double angle = turns * Math.TAU;
            float y = Y - THROW * (float) Math.cos(angle);
            return new Crank(X + THROW * (float) Math.sin(angle), y, y - 4.23f);
        }
    }

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        var pin = Crank.at(s.turns);
        var eye = s.eye;
        int l = s.lightCoords;
        wheel(eye, pose, sink, l, s);
        // Slide rod, two seals and the head of the rod. The rod is visible through
        // the window at rest. Both seals are constrained by precisely the same pin.
        solid(eye, pose, sink, l, 11.49f, pin.shoe, 7.42f, 12.74f, pin.y+1.08f, 8.58f, MINT, CHROME, STORM);
        solid(eye, pose, sink, l, 10.76f, pin.shoe-.32f, 6.68f, 13.45f, pin.shoe+.32f, 9.32f,
                CHROME, LEAD, INK);
        if (!s.far) {
            solid(eye, pose, sink, l, 10.67f, pin.shoe-.18f, 6.59f, 13.54f, pin.shoe+.12f, 9.41f,
                    HONEY, BRASS, CORK);
        }
        solid(eye, pose, sink, l, 10.75f, pin.y+.62f, 6.49f, 13.45f, pin.y+1.73f, 9.51f,
                HONEY, BRASS, CORK);
        solid(eye, pose, sink, l, 11.48f, pin.y-.49f, 4.49f, 12.72f, pin.y+1.39f, 6.53f,
                CHROME, LEAD, STORM);

        // Four sides of an actual slot, rather than a connecting rod that changes length.
        float y = pin.y;
        solid(eye, pose, sink, l, 2.47f, y+.58f, 4.46f, 7.97f, y+1.18f, 5.45f,
                MINT, CHROME, STORM);
        solid(eye, pose, sink, l, 2.47f, y-1.18f, 4.46f, 7.97f, y-.58f, 5.45f,
                CHROME, LEAD, STORM);
        solid(eye, pose, sink, l, 2.47f, y-.58f, 4.46f, 3.00f, y+.58f, 5.45f,
                CHROME, LEAD, STORM);
        solid(eye, pose, sink, l, 7.44f, y-.58f, 4.46f, 7.97f, y+.58f, 5.45f,
                MINT, CHROME, STORM);
        solid(eye, pose, sink, l, 7.97f, y-.46f, 4.51f, 11.55f, y+.46f, 5.30f,
                MINT, CHROME, STORM);
        solid(eye, pose, sink, l, pin.x-.48f, y-.49f, 4.21f, pin.x+.48f, y+.49f, 7.1f,
                HONEY, BRASS, CORK);
        if (s.close) {
            solid(eye, pose, sink, l, pin.x-.36f, y-.36f, 4.03f, pin.x+.36f, y+.36f, 4.23f,
                    0xffffedb0, HONEY, CORK);
            solid(eye, pose, sink, l, 11.53f, y+1.73f, 7.42f, 12.67f, y+1.99f, 8.58f,
                    MINT, LEAD, STORM);
        }
        // Only the output stroke that reached a recipient fills the clear check valve.
        // Low-volume top-ups produce a narrower wake. No signal means an empty window.
        if (s.releaseMb > 0 && s.discharge > 0) discharge(eye, pose, sink, l, s, pin);
        float height = 3.94f + 3.76f * s.head;
        if (!s.far) {
            solid(eye, pose, sink, l, 13.91f, height-.18f, 5.05f, 14.94f, height+.18f, 5.68f,
                    HONEY, BRASS, CORK);
        }
        var lens = s.waterLens;
        int lamp = lens.light(l);
        solid(eye, pose, sink, lamp, 1.88f, 3.91f, 1.99f, 4.49f, 4.26f, 3.26f,
                lens.top(), lens.side(), lens.shade());
        if (!s.far && s.lamp == ProcessBuffer.JAMMED) relief(pose, sink, s, lamp);
    }

    /// The telltale sits on the fitted gland. A flush floor outlet or
    /// direct bucket fill uses the pump's own check valve instead.
    private static void relief(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s, int light) {
        var lens = s.waterLens;
        int top = lens.top(), side = lens.side(), shade = lens.shade();
        switch (s.outlet) {
            case UP -> solid(s.eye, pose, sink, light, 6.88f,15.27f,10.66f,9.22f,15.82f,11.62f,top,side,shade);
            case LEFT -> solid(s.eye, pose, sink, light, .06f,10.44f,6.82f,.63f,10.96f,9.18f,top,side,shade);
            case RIGHT -> solid(s.eye, pose, sink, light, 15.34f,10.56f,6.82f,15.94f,11.08f,9.18f,top,side,shade);
            case FRONT, REAR -> {
                float z = s.outlet.z < 0 ? .06f : 15.34f;
                solid(s.eye, pose, sink, light, 6.82f,10.72f,z,9.18f,11.24f,z+.60f,top,side,shade);
            }
            case DOWN -> solid(s.eye, pose, sink, light, 8.94f,6.13f,2.16f,9.61f,7.6f,3.03f,top,side,shade);
        }
    }

    private static void wheel(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int l,
                              HydroKinetics.State s) {
        var rim = pose.copy();
        rim.translate(X, Y, 8);
        rim.rotateDegrees(Axis.ZP, 360 * s.turns);
        float angle = (float) (s.turns * Math.TAU);
        double dx = eye.x()-X, dy = eye.y()-Y;
        double u = dx*Math.cos(angle) + dy*Math.sin(angle);
        double v = dy*Math.cos(angle) - dx*Math.sin(angle);
        int steps = s.far ? 4 : 8;
        float half = s.far ? 1.86f : RIM;
        for (int i=0; i<steps; ++i) {
            var local = new SolidView(u, v, eye.z()-8);
            if (i == 0)
                solid(local, rim, sink, l, -.49f, -1.95f, -1.92f, .49f, -.06f, -.93f,
                        HONEY, BRASS, CORK);
            if ((i & 1) == 0 || s.far)
                solid(local, rim, sink, l, -.53f, .74f, -.95f, .53f, 3.53f, .95f,
                        CHROME, LEAD, STORM);
            solid(local, rim, sink, l, -half, 3.18f, -1.78f, half, RAD, 1.78f,
                    i == 0 ? HONEY : CHROME, i == 0 ? BRASS : LEAD, STORM);
            if (!s.far) {
                solid(local, rim, sink, l, -1.66f, 3.23f, -1.89f, 1.66f, 4.01f, -1.28f,
                        i == 4 ? 0xffd3f9ed : HONEY, i == 4 ? 0xff45adac : BRASS, CORK);
                if (s.close && (i&1)==0)
                    solid(local, rim, sink, l, -.28f, 3.32f, -2.01f, .28f, 3.89f, -1.84f,
                            MINT, LEAD, STORM);
            }
            double next = s.far ? v : (u+v) * .70710678118655;
            v = s.far ? -u : (v-u) * .70710678118655;
            u = next;
            rim.rotateDegrees(Axis.ZP, 360f/steps);
        }
    }

    private static void discharge(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int l,
                                  HydroKinetics.State s, Crank pin) {
        float weight = (float)Math.sqrt(s.releaseMb / (double) ProcessWater.PUMP_MB);
        float half = (.28f + weight) * (.35f+.65f*s.discharge);
        float end = 3.48f + (pin.shoe-.39f-3.48f) * s.discharge;
        solid(eye, pose, sink, l, 12.11f-half, 3.36f, 8-half, 12.11f+half, end, 8+half,
                0xffbcf7ed, 0xff4bb8d3, 0xff246489);
        float z = 2.94f;
        float x = 6.46f + 1.22f*s.discharge;
        solid(eye, pose, sink, l, x, 4.78f-half*.62f, z-half*.53f,
                8.68f, 4.78f+half*.62f, z+half*.53f, 0xffbcf7ed, 0xff4bb8d3, 0xff246489);
    }
}
