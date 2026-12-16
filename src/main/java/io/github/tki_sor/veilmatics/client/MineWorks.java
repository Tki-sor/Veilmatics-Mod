package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MineHead;
import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// A deep-wound skip and a much narrower counterweight. The train
/// reciprocates on the paid fraction of one haul; it is not a world clock.
final class MineWorks {
    static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/skip_winding.png");
    static final float AXLE_HEIGHT = 5;
    static final float AXLE_DEPTH = -.5f;
    private static final KineticSkin STEEL = cut(0, 0, 8, 4);
    private static final KineticSkin BROWN = cut(8, 0, 16, 4);
    private static final KineticSkin TIP = cut(0, 4, 8, 6);
    private static final KineticSkin TUB = cut(0, 6, 8, 10);
    private static final KineticSkin WIRE = cut(8, 4, 10, 10);
    private static final KineticSkin RIM = cut(10, 4, 16, 7);
    private static final KineticSkin DARK = cut(10, 7, 16, 10);
    private static final KineticSkin IRON = cut(0, 10, 5, 16);
    private static final KineticSkin COPPER = cut(5, 10, 10, 16);
    private static final KineticSkin SPOOL = cut(10, 10, 16, 16);
    private static final int SPOKES = 8;
    private static final double OCTANT = Math.sqrt(.5);
    private static final float STEEL_U = 2.5f / 16, STEEL_V = .5f / 16;

    private MineWorks() {}

    private static float ramp(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    static void draw(PoseStack.Pose p, VertexConsumer sink, HydroKinetics.State s) {
        var eye = new SolidView(s.eye.x(), s.eye.y() - AXLE_HEIGHT, s.eye.z() - AXLE_DEPTH);
        int light = s.lightCoords;
        float depth = 5.5f * (ramp(s.turns / .375f) - ramp((s.turns - .5f) / .44f));
        float floor = -5.125f - depth;
        float balance = -10.375f + depth;
        box(p, sink, light, eye, -3.5f, floor, -4.375f, 3.5f, floor + .5f, -.25f, DARK, STEEL);
        box(p, sink, light, eye, -3.5f, floor + .5f, -.875f, 3.5f, floor + 2.125f, -.25f, RIM, TUB);
        float slide = s.ore == 0 ? 0 : 1.375f * (ramp(s.discharge * 3) - ramp((s.discharge - .7f) / .3f));
        box(p, sink, light, eye, -3, floor + .5f + slide, -4.375f, 3, floor + 1.875f + slide, -3.875f,
                TIP, TUB);
        box(p, sink, light, eye, -1.875f, balance, 1.625f, 1.875f, balance + 2.125f, 3.375f, RIM, STEEL);
        box(p, sink, light, eye, -.1875f, balance + 2.125f, 1.875f, .1875f, 0, 2.1875f, DARK, WIRE);
        for (int side = -1; side <= 1; side += 2) {
            float x = 3.25f * side, line = 2.875f * side;
            box(p, sink, light, eye, x - .25f, floor + .5f, -4.375f, x + .25f, floor + 2.25f, -.875f, TIP, BROWN);
            box(p, sink, light, eye, line - .15625f, floor + 2, -2.1875f, line + .15625f, 0, -1.875f, DARK, WIRE);
            if (s.close)
                box(p, sink, light, eye, line - .4375f, floor + 1, -2.375f, line + .4375f, floor + 2.5f,
                        -1.625f, RIM, STEEL);
        }

        // No ore is predicted at the bottom. The signed receipt is issued
        // after destination acceptance and bound to the actual partial batch.
        if (s.ore != 0) {
            int size = Math.abs(s.ore);
            var ore = s.ore > 0 ? IRON : COPPER;
            for (int i = 0; i < size; i++) {
                float t = Math.clamp((s.discharge - .05f * i) / .85f, 0f, 1f);
                float x = (i - (size - 1) / 2f) * 1.625f;
                float z = -2.125f - 4.5f * ramp(t);
                float y = floor + .55f - 3.625f * ramp((t - .5f) * 2);
                if (t < 1) box(p, sink, light, eye, x - .75f, y, z - .6875f, x + .75f, y + 1.25f, z + .6875f, ore, ore);
            }
        }
        drum(p, sink, s, eye, depth);
        brake(p, sink, s, eye);
    }

    /// The lower gate closes at the receiving lip. A sorter that cannot
    /// unload above locks the two shoulders just below its upper crate.
    private static void brake(PoseStack.Pose p, VertexConsumer sink, HydroKinetics.State s, SolidView eye) {
        if (s.brake == MineHead.Brake.FRONT) {
            box(p, sink, s.lightCoords, eye, -3.2f, -8.27f, -7.32f, 3.2f, -7.25f, -6.18f, STEEL, DARK);
            LiquidMesh.solid(eye, p, sink, s.lightCoords, -2.65f, -7.3f, -7.36f, 2.65f, -6.8f, -6.22f,
                    s.hoistLens, STEEL_U, STEEL_V);
            return;
        }
        for (int side = -1; side <= 1; side += 2) {
            if (s.brake == MineHead.Brake.TOP) {
                float x = 3.97f * side;
                LiquidMesh.solid(eye, p, sink, s.lightCoords, x-.51f, 1.53f, 3.09f, x+.51f, 2.72f, 6.82f,
                        s.hoistLens, STEEL_U, STEEL_V);
            } else {
                float x = 5.94f * side;
                LiquidMesh.solid(eye, p, sink, s.lightCoords, x-.64f, 2.45f, -1.41f, x+.64f, 2.88f, 1.41f,
                        s.hoistLens, STEEL_U, STEEL_V);
            }
        }
    }

    private static void drum(PoseStack.Pose p, VertexConsumer sink, HydroKinetics.State s, SolidView eye, float depth) {
        int light = s.lightCoords;
        float rotation = 28 * depth;
        if (s.far) {
            box(p, sink, light, eye, -4.25f, -2, -2, 4.25f, 2, 2, SPOOL, BROWN);
            return;
        }
        double radians = Math.toRadians(rotation);
        double cos = Math.cos(radians), sin = Math.sin(radians);
        var e = new SolidView(eye.x(), eye.y() * cos + eye.z() * sin, eye.z() * cos - eye.y() * sin);
        var tilted = p.copy();
        if (rotation != 0) tilted.rotateDegrees(Axis.XP, rotation);
        for (int i = 0; i < SPOKES; i++) {
            if (i != 0) {
                tilted.rotateDegrees(Axis.XP, 45);
                e = new SolidView(e.x(), (e.y() + e.z()) * OCTANT, (e.z() - e.y()) * OCTANT);
            }
            box(tilted, sink, light, e, -3.375f, 1.25f, -.86f, 3.375f, 2.0625f, .86f, i == 1 ? TIP : SPOOL, DARK);
            for (int side = -1; side <= 1; side += 2) {
                float x = side * 3.875f;
                var band = i == 1 ? TIP : BROWN;
                box(tilted, sink, light, e, x - .5f, 1.75f, -1.125f, x + .5f, 2.6875f, 1.125f, band, RIM);
                if ((i & 1) == 0) box(tilted, sink, light, e, x - .375f, .5f, -.375f, x + .375f, 1.8125f, .375f,
                        BROWN, STEEL);
            }
        }
    }
}
