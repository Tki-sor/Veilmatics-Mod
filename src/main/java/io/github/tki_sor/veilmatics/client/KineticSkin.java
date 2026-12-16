package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// A swatch on a 16 px sheet. Moving machine parts use the same ink as
/// the inventory model without a new atlas entry for every animation frame.
record KineticSkin(float u0, float v0, float u1, float v1) {
    static KineticSkin cut(int x0, int y0, int x1, int y1) {
        return new KineticSkin((x0 + .025f) / 16, (y0 + .025f) / 16, (x1 - .025f) / 16, (y1 - .025f) / 16);
    }

    static void box(PoseStack.Pose pose, VertexConsumer sink, int light, SolidView eye,
                    float x0, float y0, float z0, float x1, float y1, float z1, KineticSkin top, KineticSkin wall) {
        int visible = eye.faces(x0, y0, z0, x1, y1, z1);
        while (visible != 0) {
            int face = Integer.numberOfTrailingZeros(visible);
            visible &= visible - 1;
            int[] corners = LiquidMesh.FACES[face];
            var paint = face == 1 ? top : wall;
            int brightness = face == 1 ? 255 : face == 0 ? 122 : face < 4 ? 176 : 208;
            int tint = 0xff000000 | brightness * 0x10101;
            for (int i = 0; i < 4; i++) {
                int point = corners[i];
                boolean x = (point & 1) != 0, y = (point & 2) != 0, z = (point & 4) != 0;
                boolean right = switch (face) {
                    case 2 -> z;
                    case 3 -> !z;
                    case 4 -> !x;
                    default -> x;
                };
                boolean lower = face < 2 ? (face == 1) == z : !y;
                sink.addVertex(pose, x ? x1 : x0, y ? y1 : y0, z ? z1 : z0)
                        .setColor(tint).setUv(right ? paint.u1 : paint.u0, lower ? paint.v1 : paint.v0)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, corners[4], corners[5], corners[6]);
            }
        }
    }
}
