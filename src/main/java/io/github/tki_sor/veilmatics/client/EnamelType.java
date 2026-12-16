package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/// Steel-top number strips share the 3×5 cut type. The last glyph is the
/// unassigned dash; a real units zero in a two-digit order still reads “0”.
final class EnamelType {
    static final Identifier FIGURES = Identifier.fromNamespaceAndPath(
            Veilmatics.MOD_ID, "textures/block/pairing_drum_type.png");

    private EnamelType() {}

    static void print(PoseStack.Pose m, VertexConsumer out, int light, float x, float y, float z, int n, int ink) {
        if (n < 10) {
            digit(m, out, light, x - .72F, y, z, n == 0 ? 10 : n, ink);
        } else {
            digit(m, out, light, x - 1.68F, y, z, n / 10, ink);
            digit(m, out, light, x + .24F, y, z, n % 10, ink);
        }
    }

    private static void digit(PoseStack.Pose m, VertexConsumer out, int light, float x, float y, float z, int n, int ink) {
        float u = (n % 4 * 4) / 16F;
        float v = (n / 4 * 5) / 16F;
        for (int i = 0; i < 4; i++) {
            boolean left = i < 2, lower = i == 1 || i == 2;
            out.addVertex(m, left ? x : x + 1.44F, y, lower ? z + 1.2F : z - 1.2F)
                    .setColor(ink).setUv(u + (left ? .01F : 2.99F) / 16F, v + (lower ? 4.99F : .01F) / 16F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(m, 0, 1, 0);
        }
    }
}
