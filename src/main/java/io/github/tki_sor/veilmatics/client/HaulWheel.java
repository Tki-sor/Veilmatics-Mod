package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// Annular running surfaces. The rim, not a painted disc, catches the cable.
/// Local X is the axle. A half-facet lead keeps the top tangent level at rest.
final class HaulWheel {
    private static final int N = 12;
    private static final double APOTHEM = Math.cos(Math.PI / N);
    private static final float[] Y = new float[N], Z = new float[N];
    private static final float[] YN = new float[N], ZN = new float[N];

    static {
        for (int i = 0; i < N; i++) {
            double angle = i * 2 * Math.PI / N;
            Y[i] = (float) Math.cos(angle - Math.PI / N);
            Z[i] = (float) Math.sin(angle - Math.PI / N);
            YN[i] = (float) Math.cos(angle);
            ZN[i] = (float) Math.sin(angle);
        }
    }

    private HaulWheel() {}

    /// Hollow, double-shouldered wheel with keyed spokes. Far wheels can
    /// omit the recessed well and fit a plain light hub instead.
    static void draw(SolidView eye, PoseStack.Pose p, VertexConsumer mesh, int light, boolean detail) {
        for (int i = 0; i < N; i++) {
            int next = (i + 1) % N;
            int shoulder = i == 0 || i == 6 ? 0xFFFFD98B : i % 3 == 0 ? 0xFFCC8451 : 0xFFB06939;
            int tread = i == 0 || i == 6 ? 0xFFF4CB88 : 0xFF6D8190;
            double radial = eye.y() * YN[i] + eye.z() * ZN[i];
            if (radial > 2.16F * APOTHEM)
                belt(p, mesh, light, i, next, 2.16F, tread, false);
            if (detail && radial < 1.52F * APOTHEM)
                belt(p, mesh, light, i, next, 1.52F, 0xFF534035, true);
            if (Math.abs(eye.x()) > .69F) {
                int side = eye.x() > 0 ? 1 : -1;
                int a = side > 0 ? i : next;
                int b = side > 0 ? next : i;
                float inner = detail ? 1.52F : .4F;
                float x = side * .69F;
                vertex(p, mesh, light, x, inner, a, shoulder, side, 0, 0);
                vertex(p, mesh, light, x, 2.16F, a, shoulder, side, 0, 0);
                vertex(p, mesh, light, x, 2.16F, b, shoulder, side, 0, 0);
                vertex(p, mesh, light, x, inner, b, shoulder, side, 0, 0);
            }
        }
        if (detail) {
            LiquidMesh.solid(eye,p,mesh,light,-.5F,-1.6F,-.24F,.5F,1.6F,.24F,0xFFE7AE65,0xFF995E36,0xFF613D31);
            LiquidMesh.solid(eye,p,mesh,light,-.49F,-.24F,-1.6F,.49F,.24F,1.6F,0xFFFFE4A8,0xFF966342,0xFF55382D);
            LiquidMesh.solid(eye,p,mesh,light,-.91F,-.58F,-.58F,.91F,.58F,.58F,0xFFECCF8F,0xFF9A6338,0xFF4A3227);
        }
    }

    private static void belt(PoseStack.Pose p, VertexConsumer m, int light, int i, int j, float radius, int colour, boolean well) {
        float ny = well ? -YN[i] : YN[i], nz = well ? -ZN[i] : ZN[i];
        int a = well ? j : i, b = well ? i : j;
        vertex(p,m,light,-.69F,radius,a,colour,0,ny,nz);
        vertex(p,m,light,-.69F,radius,b,colour,0,ny,nz);
        vertex(p,m,light, .69F,radius,b,colour,0,ny,nz);
        vertex(p,m,light, .69F,radius,a,colour,0,ny,nz);
    }

    private static void vertex(PoseStack.Pose p, VertexConsumer m, int light, float x, float r, int i,
                               int colour, int nx, float ny, float nz) {
        m.addVertex(p, x, Y[i] * r, Z[i] * r).setColor(colour)
                .setUv(LiquidMesh.WHITE, LiquidMesh.WHITE).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, nx, ny, nz);
    }
}
