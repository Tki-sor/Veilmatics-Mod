package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// A small machined wheel, cut from the same sheet as the fixed arm.
/// Flat sides and a continuous cap give it a readable eight-sided profile
/// even when seen edge on. Only the visible cap and visible flats are sent.
final class JointMetal {
    private JointMetal() {}

    private static final float T = .41421356F, D = .70710677F;
    private static final float[] U = {-T, T, 1, 1, T, -T, -1,-1};
    private static final float[] V = {-1,-1,-T, T, 1,  1,  T,-T};
    private static final float[] NU = {0, D,1,D,0,-D,-1,-D};
    private static final float[] NV = {-1,-D,0,D,1,D,0,-D};

    /// For an axle the cap plane is (Y,Z); for the turntable it is (Z,X).
    /// Both bases are right handed, so they can share the strip winding.
    static void cut(PoseStack.Pose p, VertexConsumer out, int light, SolidView eye,
                    boolean axle, float x, float y, float z, float radius, float half,
                    KineticSkin face, KineticSkin rim) {
        double du = axle ? eye.y() - y : eye.z() - z;
        double dv = axle ? eye.z() - z : eye.x() - x;
        double height = axle ? eye.x() - x : eye.y() - y;
        if (Math.abs(height) > half) {
            int direction = height > 0 ? 1 : -1;
            int shade = axle ? 223 : direction > 0 ? 255 : 137;
            for (int i = 1; i <= 5; i += 2) {
                for (int k = 0; k < 4; k++) {
                    int index = k == 0 ? 0 : i + (direction > 0 ? k - 1 : 3 - k);
                    float s = (V[index] + 1) * .5F;
                    float t = ((axle ? -U[index] : U[index]) + 1) * .5F;
                    put(p, out, light, shade, axle, x, y, z, radius, index, direction * half,
                            face.u0() + s * (face.u1() - face.u0()), face.v0() + t * (face.v1() - face.v0()),
                            0, 0, direction);
                }
            }
        }
        for (int i = 0; i < 8; ++i) {
            float u = NU[i], v = NV[i];
            if (du * u + dv * v <= radius) continue;
            int shade = axle ? 201 + (int) (46 * u + 7 * v) : 188 + (int) (23 * u - 12 * v);
            int j = (i + 1) & 7;
            put(p, out, light, shade, axle, x, y, z, radius, i, -half, rim.u0(), rim.v1(), u, v, 0);
            put(p, out, light, shade, axle, x, y, z, radius, j, -half, rim.u1(), rim.v1(), u, v, 0);
            put(p, out, light, shade, axle, x, y, z, radius, j,  half, rim.u1(), rim.v0(), u, v, 0);
            put(p, out, light, shade, axle, x, y, z, radius, i,  half, rim.u0(), rim.v0(), u, v, 0);
        }
    }

    private static void put(PoseStack.Pose p, VertexConsumer out, int light, int shade,
                            boolean axle, float x, float y, float z, float radius, int i,
                            float offset, float s, float t, float u, float v, float w) {
        float a = U[i] * radius, b = V[i] * radius;
        out.addVertex(p, x + (axle ? offset : b), y + (axle ? a : offset), z + (axle ? b : a))
                .setColor(0xFF000000 | shade * 0x10101).setUv(s, t)
                .setLight(light).setOverlay(OverlayTexture.NO_OVERLAY)
                .setNormal(p, axle ? w : v, axle ? u : w, axle ? v : u);
    }
}
