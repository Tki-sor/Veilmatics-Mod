package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.PipeProfile.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/// Fluid follows the same mitres as the rails. The four corners of each section
/// form a convex trapezium in the bend plane, extruded along its normal. A wet
/// riser is clipped at the *horizontal* tank surface, not normal to the elbow.
/// One scratch object is reused for all visible elbows in a submitted frame.
final class MitredBore {
    private static final float EPS = 1e-6f;
    private static final int AXIAL = 0, SKIN = 1, LEVEL = 2;
    private static final float[] DISTANCE = distances();
    static float knot(int i) { return DISTANCE[i]; }
    private static float[] distances() {
        var sample = bend(1 | 4);
        double leg = sample.a().centre().distanceTo(sample.b().centre());
        double diagonal = sample.b().centre().distanceTo(sample.c().centre());
        float first = (float) (leg / (2 * leg + diagonal));
        return new float[]{0, first, 1 - first, 1};
    }

    // x along the first arm, z along the last arm. w is their cross product.
    private final float[] rawX = new float[4], rawZ = new float[4];
    private final float[] x = new float[6], z = new float[6];
    private final int[] edge = new int[6];
    private int n;
    private Vec3 a = Vec3.ZERO, b = Vec3.ZERO, w = Vec3.ZERO;
    private float cx, cy, cz;

    /// All distances other than the normalized interval are expressed in blocks.
    void draw(PoseStack.Pose pose, VertexConsumer out, int light, Sweep path, float cx, float cy, float cz,
              float radius, float top, float start, float end, int upper, int side, int lower) {
        if (end - start < EPS || radius < EPS || top <= -.5f) return;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        a = path.radial();
        b = path.along();
        w = path.section(0).v();
        // Direction ordinals put DOWN/UP first, so any vertical arm is always a.
        float front = w.y > 0 ? Math.min(top, radius) : radius;
        float rear = w.y < 0 ? -Math.min(top, radius) : -radius;
        if (front - rear < EPS) return;
        // The frame is camera-relative. Project the eye into the elbow once;
        // all three mitres share this coordinate system, including a wet riser.
        float eyeW = (float) -(cx*w.x + cy*w.y + cz*w.z);
        float eyeX = (float) -(cx*a.x + cy*a.y + cz*a.z);
        float eyeZ = (float) -(cx*b.x + cy*b.y + cz*b.z);
        for (int index = 0; index < path.pieces(); index++) {
            float p = path.at(index), q = path.at(index + 1);
            float low = Math.max(start, p), high = Math.min(end, q);
            if (high - low < EPS) continue;
            Ring one = path.section(index), two = path.section(index + 1);
            cut(one, two, (low - p) / (q - p), -radius, 0);
            cut(one, two, (low - p) / (q - p),  radius, 1);
            cut(one, two, (high - p) / (q - p), radius, 2);
            cut(one, two, (high - p) / (q - p),-radius, 3);
            clip(top, low == start && start > 0, high == end && end < 1);
            if (n < 3) continue;
            // The near and far faces of a five-sided sliver need one extra triangle.
            for (int i = 1; i < n - 1; i += 2) {
                int last = Math.min(i + 2, n - 1);
                if (eyeW > front) face(pose, out, light, front, 0, i, i + 1, last, 1,
                        colour((float)w.y, upper, side, lower));
                if (eyeW < rear) face(pose, out, light, rear, 0, last, i + 1, i, -1,
                        colour((float)-w.y, upper, side, lower));
            }
            for (int i = 0, j = n - 1; i < n; j = i++) {
                if (edge[i] == AXIAL) continue;
                float nx = z[i] - z[j], nz = x[j] - x[i];
                if (nx*(eyeX-x[i]) + nz*(eyeZ-z[i]) <= 0) continue;
                float length = (float) Math.sqrt(nx * nx + nz * nz);
                if (length < EPS) continue;
                nx /= length;
                nz /= length;
                float dx = (float) (nx * a.x + nz * b.x);
                float dy = (float) (nx * a.y + nz * b.y);
                float dz = (float) (nx * a.z + nz * b.z);
                int tone = edge[i] == LEVEL ? upper : colour(dy, upper, side, lower);
                point(pose,out,light,j,rear, dx,dy,dz,tone);
                point(pose,out,light,i,rear, dx,dy,dz,tone);
                point(pose,out,light,i,front,dx,dy,dz,tone);
                point(pose,out,light,j,front,dx,dy,dz,tone);
            }
        }
    }

    private static int colour(float dy, int upper, int side, int lower) {
        return dy > .50f ? upper : dy < -.50f ? lower : side;
    }

    private void cut(Ring one, Ring two, float t, float r, int i) {
        rawX[i] = lerp(one, two, t, r, a);
        rawZ[i] = lerp(one, two, t, r, b);
    }

    private static float lerp(Ring one, Ring two, float t, float r, Vec3 axis) {
        double p = one.centre().dot(axis) / 16 + one.u().dot(axis) * r;
        double q = two.centre().dot(axis) / 16 + two.u().dot(axis) * r;
        return (float)(p + t * (q - p));
    }

    private void clip(float top, boolean capFirst, boolean capLast) {
        n = 0;
        for (int i = 0, j = 3; i < 4; j = i++) {
            int kind = (i == 1 && !capFirst || i == 3 && !capLast) ? AXIAL : SKIN;
            if (a.y != 0) {
                float h0 = (float)(rawX[j] * a.y), h1 = (float)(rawX[i] * a.y);
                boolean in = h1 <= top;
                if ((h0 <= top) != in) {
                    float fraction = (top - h0) / (h1 - h0);
                    append((float)(top * a.y), rawZ[j] + fraction * (rawZ[i] - rawZ[j]), in ? LEVEL : kind);
                }
                if (!in) continue;
            }
            append(rawX[i], rawZ[i], kind);
        }
        if (n > 1 && coincident(x[0], z[0], n-1)) {
            edge[0] = edge[n-1];
            n--;
        }
    }

    private void append(float u, float v, int kind) {
        if (n > 0 && coincident(u, v, n-1)) return;
        x[n] = u;
        z[n] = v;
        edge[n++] = kind;
    }

    private boolean coincident(float u, float v, int i) {
        return Math.abs(x[i] - u) < EPS && Math.abs(z[i] - v) < EPS;
    }

    private void face(PoseStack.Pose pose, VertexConsumer out, int light, float height,
                      int i, int j, int k, int l, int sign, int tone) {
        float dx = (float)w.x * sign, dy = (float)w.y * sign, dz = (float)w.z * sign;
        point(pose,out,light,i,height,dx,dy,dz,tone);
        point(pose,out,light,j,height,dx,dy,dz,tone);
        point(pose,out,light,k,height,dx,dy,dz,tone);
        point(pose,out,light,l,height,dx,dy,dz,tone);
    }

    private void point(PoseStack.Pose pose, VertexConsumer out, int light, int i, float offset,
                       float dx, float dy, float dz, int tone) {
        float u = (float) (cx + a.x * x[i] + b.x * z[i] + w.x * offset);
        float v = (float) (cy + a.y * x[i] + b.y * z[i] + w.y * offset);
        float s = (float) (cz + a.z * x[i] + b.z * z[i] + w.z * offset);
        out.addVertex(pose, u, v, s).setColor(tone).setUv(LiquidMesh.WHITE, LiquidMesh.WHITE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, dx, dy, dz);
    }
}
