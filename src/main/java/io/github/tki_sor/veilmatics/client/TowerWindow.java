package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// Fitted octagonal water, with just the visible wall panels and three quads
/// per exposed meniscus. A brass collar follows the wet edge, never the clock.
final class TowerWindow {
    private static final float R = 4.83f / 16, T = R * .41421356f, DIAG = .70710677f;
    private static final float[] X = {-T, T, R, R, T, -T, -R,-R};
    private static final float[] Z = {-R,-R,-T, T, R,  R,  T,-T};
    private static final float[] NX = {0,DIAG,1,DIAG,0,-DIAG,-1,-DIAG};
    private static final float[] NZ = {-1,-DIAG,0,DIAG,1,DIAG,0,-DIAG};

    private TowerWindow() {}

    static void draw(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light, float fill, boolean detailed) {
        float top = ReserveGlass.height(fill);
        float line = Math.max(.127f, top - (detailed ? .019f : 0));
        for (int i = 0; i < 8; i++) {
            if ((eye.x() - .5) * NX[i] + (eye.z() - .5) * NZ[i] <= R) continue;
            if (line > .127f)
                face(pose, out, light, i, .127f, line, (i & 1) == 0 ? 0xFF197EB2 : 0xFF28A8CF);
            if (line < top) face(pose, out, light, i, line, top, 0xFF74E9FB);
        }
        if (eye.y() > top) {
            lid(pose, out, light, top, true);
            if (detailed) {
                LiquidMesh.cap(pose,out,light,.34f,top+.001f,.29f,.49f,.313f,0xFF9DEFFF);
                LiquidMesh.cap(pose,out,light,.53f,top+.001f,.29f,.573f,.313f,0xFFC4F9FF);
            }
        }
        if (eye.y() < .127) lid(pose, out, light, .127f, false);
        if (!detailed) return;
        float y = Math.clamp(top, .164f, .836f);
        // Clamped float shoes sit outside the window. At the stops the
        // waterline itself, not an extrapolated pointer, shows exact fill.
        for (int i = 0; i < 8; i += 2) {
            if ((eye.x() - .5) * NX[i] + (eye.z() - .5) * NZ[i] <= R) continue;
            float x = .5f + NX[i] * .336f + NZ[i] * .145f;
            float z = .5f + NZ[i] * .336f - NX[i] * .145f;
            float w = i % 4 == 0 ? .045f : .019f, d = i % 4 == 0 ? .019f : .045f;
            LiquidMesh.solid(eye, pose, out, light,x-w,y-.023f,z-d,x+w,y+.023f,z+d,
                    0xFFFFF4AC,0xFFFFBA53,0xFF9E5126);
        }
    }

    private static void lid(PoseStack.Pose pose, VertexConsumer out, int light, float y, boolean up) {
        int colour = up ? 0xFF4BDDFC : 0xFF174C73;
        for (int i = 1; i <= 5; i += 2) {
            vertex(pose,out,light,0,y,colour,0,up?1:-1,0);
            vertex(pose,out,light,up?i+2:i,y,colour,0,up?1:-1,0);
            vertex(pose,out,light,i+1,y,colour,0,up?1:-1,0);
            vertex(pose,out,light,up?i:i+2,y,colour,0,up?1:-1,0);
        }
    }

    private static void face(PoseStack.Pose pose, VertexConsumer out, int light, int i, float low, float high, int colour) {
        int j = (i + 1) & 7;
        vertex(pose, out, light, i, low, colour, NX[i], 0, NZ[i]);
        vertex(pose, out, light, i, high, colour, NX[i], 0, NZ[i]);
        vertex(pose, out, light, j, high, colour, NX[i], 0, NZ[i]);
        vertex(pose, out, light, j, low, colour, NX[i], 0, NZ[i]);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, int light,
                               int i, float y, int ink, float nx, float ny, float nz) {
        out.addVertex(pose, X[i] + .5f, y, Z[i] + .5f).setColor(ink)
                .setUv(LiquidMesh.WHITE, LiquidMesh.WHITE).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }
}
