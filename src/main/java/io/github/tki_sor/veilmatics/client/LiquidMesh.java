package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/// Small solid volumes behind translucent glass. Single atlas sample leaves the pixel art edges crisp.
final class LiquidMesh {
    static final Identifier SPRITE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/block/fluid_pipe.png");
    static final float WHITE = 15.5f / 16;
    static final int[][] FACES = {
            {0, 1, 5, 4, 0,-1, 0}, {2, 6, 7, 3, 0, 1, 0},
            {0, 4, 6, 2,-1, 0, 0}, {1, 3, 7, 5, 1, 0, 0},
            {0, 2, 3, 1, 0, 0,-1}, {4, 5, 7, 6, 0, 0, 1}
    };
    private LiquidMesh() {}

    /// A single coloured face on a moving part, rather than six coincident boxes per accent.
    static void cap(PoseStack.Pose pose, VertexConsumer out, int light,
                    float x0, float y, float z0, float x1, float z1, int colour) {
        for (int i = 0; i < 4; i++) {
            out.addVertex(pose, i < 2 ? x0 : x1, y, i == 1 || i == 2 ? z1 : z0)
                    .setColor(colour).setUv(WHITE, WHITE).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose, 0, 1, 0);
        }
    }

    static void volume(PoseStack.Pose pose, VertexConsumer out, int light,
                       float x0, float y0, float z0, float x1, float y1, float z1, int upper, int wall, int lower) {
        write(63,pose,out,light,x0,y0,z0,x1,y1,z1,upper,wall,lower,WHITE,WHITE);
    }

    /// Emit only boundary walls for a liquid or platform made of adjoining cells.
    static void joinedVolume(int mask,PoseStack.Pose pose,VertexConsumer out,int light,float x0,float y0,float z0,float x1,float y1,float z1,int top,int wall,int bottom){
        write(mask,pose,out,light,x0,y0,z0,x1,y1,z1,top,wall,bottom,WHITE,WHITE);
    }

    static void solid(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light,
                      float x0, float y0, float z0, float x1, float y1, float z1, int upper, int wall, int lower) {
        write(eye.faces(x0,y0,z0,x1,y1,z1),pose,out,light,x0,y0,z0,x1,y1,z1,upper,wall,lower,WHITE,WHITE);
    }

    static void solid(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int worldLight,
                      float x0, float y0, float z0, float x1, float y1, float z1, RunLight.Lens lens) {
        solid(eye, pose, out, worldLight, x0, y0, z0, x1, y1, z1, lens, WHITE, WHITE);
    }

    /// Pick a pale swatch on the moving part's own sheet to keep the
    /// contact in the same geometry submission as the steel around it.
    static void solid(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int worldLight,
                      float x0, float y0, float z0, float x1, float y1, float z1, RunLight.Lens lens, float u, float v) {
        write(eye.faces(x0,y0,z0,x1,y1,z1),pose,out,lens.light(worldLight),x0,y0,z0,x1,y1,z1,
                lens.top(),lens.side(),lens.shade(),u,v);
    }

    /// A moving film on an opaque sleeve has no end caps of its own.
    static void sleeve(PoseStack.Pose pose, VertexConsumer out, int light, int caps,
                       float x0, float y0, float z0, float x1, float y1, float z1, int top, int wall, int bottom) {
        int visible = SolidView.RELATIVE.faces(x0, y0, z0, x1, y1, z1);
        write(visible & ~caps,pose,out,light,x0,y0,z0,x1,y1,z1,top,wall,bottom,WHITE,WHITE);
    }

    private static void write(int mask, PoseStack.Pose pose, VertexConsumer out, int light,
                              float x0, float y0, float z0, float x1, float y1, float z1, int upper, int wall, int lower,
                              float u, float v) {
        for (int face = 0; face < FACES.length; face++) {
            if ((mask & 1 << face) == 0) continue;
            int[] points = FACES[face];
            int colour = face == 1 ? upper : face == 0 ? lower : wall;
            for (int i = 0; i < 4; i++) {
                int point = points[i];
                out.addVertex(pose, (point & 1) == 0 ? x0 : x1, (point & 2) == 0 ? y0 : y1, (point & 4) == 0 ? z0 : z1)
                        .setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(pose, points[4], points[5], points[6]);
            }
        }
    }
}
