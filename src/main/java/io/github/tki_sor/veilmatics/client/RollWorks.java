package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// The top drive winds on payment. The work roll follows the stock down
/// between the guides and returns before the belt hands off the product.
final class RollWorks {
    private static final float PARK = -4.1F, RADIUS = 3.4F;
    // Bare belt in the block below; a crown occupies the tread's shoe.
    private static final float BED = 16 * (ConveyorMotion.DECK + .004F) - 24;

    private RollWorks() {}

    /// The three inputs are plain items, normally sprites. A resource pack
    /// may instead bake a thicker, already horizontal blank.
    static float surface(@Nullable ItemStackRenderState icon) {
        if (icon == null) return BED + .4F;
        var box = icon.getModelBoundingBox();
        float w = (float) box.getXsize(), h = (float) box.getYsize(), d = (float) box.getZsize();
        boolean flat = ConveyorMotion.laidFlat(w, h, d);
        float scale = TransportRenderer.cargoScale(Math.max(w, flat ? d : h));
        float height = 16 * scale * (flat ? h : d);
        return BED + (Float.isFinite(height) && height > 0 ? height : .4F);
    }

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        float spin = (float) (s.turns * Math.TAU);
        float cos = (float) Math.cos(spin), sin = (float) Math.sin(spin);
        int line = s.gear == 0 ? (s.live ? 0xffe4ac6a : 0xffb17f51) : (s.live ? 0xff78c7be : 0xff4a8584);
        if (s.eye.y() > 7.9f) {
            var lens = s.rollBearing;
            LiquidMesh.cap(pose, sink, lens.light(s.lightCoords), 5.32f, 7.89f, -1.68f, 7.37f, 1.68f, lens.top());
        }
        var stop = s.rollStop;
        if (stop != null)
            LiquidMesh.solid(s.eye, pose, sink, stop.light(s.lightCoords),
                    -1.92F, 2.3F, -6.66F, 1.92F, 2.94F, -5.5F, stop.top(), stop.side(), stop.shade());

        float y = axleY(s.rollBite, spin, s.far, s.rollSurface);
        float z = (s.rollBite - .5F) * (PARK - y) * .58F;
        drum(pose, sink, s, y, z, RADIUS, cos, sin, line, false);
        drum(pose, sink, s, 2.72F, 0, 3.32F, cos, -sin, line, true);
        if (!s.far && y < PARK - .02F) {
            for (int side = -1; side <= 1; side += 2) {
                float x = side * 5.94F;
                LiquidMesh.solid(s.eye, pose, sink, s.lightCoords,
                        x - .49F, y, -.56F, x + .49F, PARK, .56F, 0xff889da1, 0xff506775, 0xff293e4b);
                LiquidMesh.solid(s.eye, pose, sink, s.lightCoords,
                        x - .98F, y - 1.07F, z - 1.24F, x + .98F, y + 1.07F, z + 1.24F,
                        0xffca925f, 0xff9f633f, 0xff513a34);
            }
        }
        if (s.filingAge >= 0)
            WorkDust.HOT.drawPixels(pose, sink, s.lightCoords, 1.42F, s.rollSurface + .34F, -3.10F,
                    Direction.NORTH, s.filingAge);
        if (!s.close) return;
        y = 2.72F + 2.46F * cos;
        z = -2.46F * sin;
        // Projecting rivet follows the upper axle. The split casing
        // covers both end plates, so no internal disk faces are needed.
        for (int side = -1; side <= 1; side += 2) {
            if (s.eye.x() * side < 7.75) continue;
            float x = side * 7.75F;
            LiquidMesh.solid(s.eye, pose, sink, s.lightCoords,
                    x - .22F, y - .53F, z - .53F, x + .22F, y + .53F, z + .53F,
                    0xffffecc8, line, 0xff875538);
        }
    }

    /// Account for the flat that actually touches the stock: the corner
    /// and the middle of a face lie at different distances from the axle.
    static float axleY(float bite, float spin, boolean far, float surface) {
        if (bite <= 0 || bite >= 1) return PARK;
        float t = Math.min(1, Math.min(bite, 1 - bite) / .34F);
        float step = (float) Math.TAU / (far ? 8 : 12);
        float offset = spin - step * Math.round(spin / step);
        float contact = Math.min(PARK, surface + RADIUS * (float) Math.cos(offset));
        return PARK + (contact - PARK) * t * t * (3 - 2 * t);
    }

    private static void drum(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                             float cy, float cz, float radius, float cos, float sin, int key, boolean top) {
        int flats = s.far ? 8 : 12;
        // Half-facet rotations for an octagon (22.5°) and dodecagon (15°).
        float d = s.far ? .92387953F : .96592583F;
        float h = s.far ? .38268343F : .25881905F;
        for (int i = 0; i < flats; i++) {
            float ny = cos * d - sin * h, nz = sin * d + cos * h;
            float nextY = ny * d - nz * h, nextZ = nz * d + ny * h;
            if (ny * (s.eye.y() - cy) + nz * (s.eye.z() - cz) > d * radius) {
                int offset = i % (flats / 2);
                int wall = offset == 0 ? key : offset == 1 ? 0xff3e5261
                        : top ? (i % 3 == 0 ? 0xff985c39 : 0xffba7848)
                        : (i % 3 == 0 ? 0xff748b91 : 0xff9aafb3);
                float y0 = cy + radius * cos, z0 = cz + radius * sin;
                float y1 = cy + radius * nextY, z1 = cz + radius * nextZ;
                float length = 5.35F;
                float face = s.close && top ? 4.18F : length;
                stripe(pose, sink, s, -face, face, y0, z0, y1, z1, ny, nz, wall);
                if (face != length) {
                    int knurl = offset == 0 ? 0xffeac28b : i % 2 == 0 ? 0xff4c6370 : 0xff394c5a;
                    stripe(pose, sink, s, -length, -face, y0, z0, y1, z1, ny, nz, knurl);
                    stripe(pose, sink, s, face, length, y0, z0, y1, z1, ny, nz, knurl);
                }
            }
            cos = nextY;
            sin = nextZ;
        }
    }

    private static void stripe(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State state,
                               float left, float right, float y0, float z0, float y1, float z1, float ny, float nz, int color) {
        point(pose, sink, state, left, y0, z0, ny, nz, color);
        point(pose, sink, state, left, y1, z1, ny, nz, color);
        point(pose, sink, state, right, y1, z1, ny, nz, color);
        point(pose, sink, state, right, y0, z0, ny, nz, color);
    }

    private static void point(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State state,
                              float x, float y, float z, float ny, float nz, int color) {
        sink.addVertex(pose, x, y, z).setColor(color).setUv(LiquidMesh.WHITE, LiquidMesh.WHITE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(state.lightCoords).setNormal(pose, 0, ny, nz);
    }
}
