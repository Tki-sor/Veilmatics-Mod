package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.PipeProfile.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

/// Project each output corner back into the conduit, independently of the clipper.
/// This detects liquid breaking through the inner angle, inverted triangles in
/// the up/down planes, or a free surface slanting through a water-filled elbow.
final class MitredBoreTest implements VertexConsumer {
    private static final float EPS = 2e-5f;
    private final Vec3[] quad = new Vec3[4];
    private Vec3 first, last, normal;
    private int vertices, samples, ox, oy, oz;
    private boolean start, end;
    private float fill, radius;

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private void sample(MitredBore bore, PoseStack.Pose pose, Bend path, float r, float top, float lo, float hi) {
        first = vector(path.first());
        last = vector(path.last());
        normal = first.cross(last);
        fill = top;
        radius = r;
        start = end = false;
        vertices = 0;
        // Opposing oblique views put the eye on opposite sides of every
        // possible plane. Between the two views each face must be sent once.
        for (int sign : new int[]{1,-1}) {
            ox = sign;
            oy = 2*sign;
            oz = 3*sign;
            int firstVertex = vertices;
            bore.draw(pose, this, 0, path, ox,oy,oz,r,top,lo,hi,2,1,0);
            require((vertices & 3) == 0, "Unterminated quad");
            if (top == .5f && lo == 0 && hi == 1)
                require(vertices - firstVertex == 24, "Elbow did not skip hidden skin");
        }
        if (lo == 0 && hi == 1) {
            boolean shouldBeWet = top > (first.y < 0 ? -.5f : -r);
            require(shouldBeWet == (vertices > 0), "Wet / dry crossing");
            require(start == (first.y < 0 ? top > -.5f : first.y > 0 ? top >= .5f : top > -r), "First port");
            require(end == (top > -r), "Last port");
            if (top == .5f) require(vertices == 48, "Hidden internal walls");
        } else if (top == .5f) {
            require(start == (lo == 0) && end == (hi == 1), "Moving streak escaped its interval");
        }
        samples++;
    }

    @Override public VertexConsumer addVertex(float x, float y, float z) {
        var point = new Vec3(x-ox, y-oy, z-oz);
        double a = point.dot(first), b = point.dot(last), w = point.dot(normal);
        double m = Math.sqrt(2) - 1, turn = 2.5 / 16;
        double inward = a - m*b >= turn ? b : b - m*a >= turn ? a : (a + b - turn) / (1 + m);
        require(Math.max(a, b) <= .5 + EPS, "Extends through block face");
        require(point.y <= fill + EPS, "Liquid above reserve level");
        require(Math.abs(inward) <= radius + EPS && Math.abs(w) <= radius + EPS, "Cuts into an elbow rail");
        start |= a > .5 - EPS;
        end |= b > .5 - EPS;
        quad[vertices++ & 3] = point;
        return this;
    }

    @Override public VertexConsumer setNormal(float x, float y, float z) {
        if ((vertices & 3) == 0) {
            var axis = new Vec3(x,y,z);
            require(axis.dot(quad[0].add(ox,oy,oz)) < EPS, "Back plane submitted");
            var diagonal = quad[2].subtract(quad[0]);
            var normal = quad[1].subtract(quad[0]).cross(diagonal)
                    .add(diagonal.cross(quad[3].subtract(quad[0])));
            require(normal.dot(axis) > 0, "Inside out or degenerate");
        }
        return this;
    }

    @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
    @Override public VertexConsumer setColor(int color) { return this; }
    @Override public VertexConsumer setUv(float u, float v) { return this; }
    @Override public VertexConsumer setUv1(int u, int v) { return this; }
    @Override public VertexConsumer setUv2(int u, int v) { return this; }
    @Override public VertexConsumer setUv3(float u, float v) { return this; }
    @Override public VertexConsumer setLineWidth(float width) { return this; }

    static void run() {
        var capture = new MitredBoreTest();
        var pose = new PoseStack().last();
        var mesh = new MitredBore();
        for (int mask=0; mask<=ALL; mask++) {
            var bend = bend(mask);
            if (bend == null) continue;
            for (float r : new float[]{.0125f,.09f,3f/32,3f/32+.004f}) {
                for (int i = -128; i <= 128; i++)
                    capture.sample(mesh,pose,bend,r,i/256f,0,1);
                for (float v : new float[]{-r, r, -.15625f, .15625f})
                    capture.sample(mesh,pose,bend,r,v,0,1);
                for (int i = 1; i < 280; i++)
                    capture.sample(mesh,pose,bend,r,.5f,Math.max(0,i/256f-.09375f), Math.min(1,i/256f));
                capture.sample(mesh,pose,bend,r,.5f,0,.5f);
                capture.sample(mesh,pose,bend,r,.5f,.5f,1);
            }
        }
        System.out.println(capture.samples + " wet corners, surface clips and moving streaks");
    }
}
