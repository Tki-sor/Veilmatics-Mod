package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;

/// Two meshing rolls, one above the belt throat and one exposed in the
/// crown. Their witness lines move only on actual, paid indexing events.
final class RollWorks {
    private RollWorks() {}

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        float spin = (float) (s.turns * Math.TAU);
        // Keep the rough/finish bands distinct even on an unpowered line.
        // The lamp in the right bearing is driven only by paid roll travel.
        int line = s.gear == 0 ? (s.live ? 0xffe4ac6a : 0xffb17f51) : (s.live ? 0xff78c7be : 0xff4a8584);
        if (s.eye.y() > 7.9f) {
            var lens = (s.live ? RunLight.WORK : RunLight.OFF).still();
            LiquidMesh.cap(pose, sink, lens.light(s.lightCoords), 5.32f, 7.89f, -1.68f, 7.37f, 1.68f, lens.top());
        }
        drum(pose, sink, s, -4.1F, 3.4F, spin, line, false);
        drum(pose, sink, s, 2.72F, 3.32F, -spin, line, true);
        // Same material and draw as the rolls. The nip sits 0.65 pixels
        // below the centre, opening towards the conveyor exit.
        if (s.filingAge >= 0) {
            WorkDust.HOT.drawPixels(pose, sink, s.lightCoords, 1.824F, -.65F, -1.952F,
                    Direction.NORTH, s.filingAge);
        }
        if (!s.close) return;
        float y = 2.72F + 2.46F * (float) Math.cos(spin);
        float z = -2.46F * (float) Math.sin(spin);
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

    private static void drum(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                             float cy, float radius, float angle, int key, boolean top) {
        int flats = s.far ? 8 : 12;
        float stride = (float) Math.TAU / flats;
        float d = (float) Math.cos(stride * .5F);
        float h = (float) Math.sin(stride * .5F);
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        for (int i = 0; i < flats; i++) {
            float ny = cos * d - sin * h, nz = sin * d + cos * h;
            float nextY = ny * d - nz * h, nextZ = nz * d + ny * h;
            if (ny * (s.eye.y() - cy) + nz * s.eye.z() > d * radius) {
                int offset = i % (flats / 2);
                int wall = offset == 0 ? key : offset == 1 ? 0xff304051
                        : top ? (i % 3 == 0 ? 0xff96542e : 0xffc88248)
                        : (i % 3 == 0 ? 0xff718692 : 0xffa9bec2);
                float y0 = cy + radius * cos, z0 = radius * sin;
                float y1 = cy + radius * nextY, z1 = radius * nextZ;
                float length = 5.35F;
                float face = s.close && top ? 4.18F : length;
                stripe(pose, sink, s, -face, face, y0, z0, y1, z1, ny, nz, wall);
                if (face != length) {
                    int knurl = offset == 0 ? 0xffffe5ae : i % 2 == 0 ? 0xff526373 : 0xff273743;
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
