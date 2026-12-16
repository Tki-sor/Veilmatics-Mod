package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.server.RiserGlassBlock;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// Fitted octagonal water, with just the visible wall panels and three quads
/// per exposed meniscus. A brass collar follows the wet edge, never the clock.
final class TowerWindow {
    private static final float R = 4.83f / 16, T = R * .41421356f, DIAG = .70710677f;
    private static final float[] X = {-T, T, R, R, T, -T, -R,-R};
    private static final float[] Z = {-R,-R,-T, T, R,  R,  T,-T};
    private static final float[] NX = {0,DIAG,1,DIAG,0,-DIAG,-1,-DIAG};
    private static final float[] NZ = {-1,-DIAG,0,DIAG,1,DIAG,0,-DIAG};

    static final int LOWER = 1, UPPER = 2, AT_STOP = 4;

    private TowerWindow() {}

    /// Capture the visible joint, never a predicted amount. A missing packet,
    /// a removed cell or a cutaway at this course leaves a real free surface.
    /// Both neighbours are in this block's own chunk; no loads or BE creation.
    static int links(ProcessBuffer cell, boolean riser) {
        var level = cell.getLevel();
        var here = cell.getBlockPos();
        int amount = cell.waterMb();
        boolean full = amount == (riser ? TowerHead.COURSE_MB : TowerHead.BASE_MB);
        if (level == null || amount <= 0 || (!riser && !full)) return 0;
        var chunk = level.getChunkSource().getChunkNow(here.getX() >> 4, here.getZ() >> 4);
        if (chunk == null) return 0;
        var sections = chunk.getBlockEntities();
        int links = 0;
        if (full && here.getY() < WorkshopCutaway.ceiling()) {
            var next = here.above();
            if (sections.get(next) instanceof ProcessBuffer over && !over.isRemoved()
                    && over.getBlockState().getBlock() instanceof RiserGlassBlock && over.waterMb() > 0) {
                links |= UPPER;
            } else if (!(chunk.getBlockState(next).getBlock() instanceof RiserGlassBlock)) {
                // A dry upper course or a temporarily missing neighbour tag
                // must not trip the upper float. Cutting the roof off cannot
                // turn a middle course into the final one either.
                links |= AT_STOP;
            }
        }
        if (riser && sections.get(here.below()) instanceof ProcessBuffer under && !under.isRemoved()) {
            var type = under.getBlockState().getBlock();
            if (type instanceof SurgeTankBlock && under.waterMb() == TowerHead.BASE_MB
                    || type instanceof RiserGlassBlock && under.waterMb() == TowerHead.COURSE_MB)
                links |= LOWER;
        }
        return links;
    }

    /// A captive brass crossbar floats up behind the inspection pane at the
    /// full stop only. It sits clear of the lower, manually-set reserve bands.
    /// The 8 B upper stop and 16 B base both cross a synced bucket boundary.
    static void stop(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light) {
        if (eye.y() <= .872) return;
        var lens = RunLight.FULL.still();
        LiquidMesh.solid(eye,pose,out,light,.364f,.873f,.326f,.636f,.882f,.423f,
                0xFF384754,0xFF253944,0xFF1D2A37);
        LiquidMesh.solid(eye,pose,out,lens.light(light),.395f,.882f,.337f,.605f,.895f,.412f,
                lens.top(),lens.side(),lens.shade());
    }

    static void throat(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light, float top) {
        for (int i = 0; i < 8; i++) {
            if ((eye.x() - .5) * NX[i] + (eye.z() - .5) * NZ[i] <= R) continue;
            face(pose, out, light, i, top, 1, (i & 1) == 0 ? 0xFF246E98 : 0xFF368EB0);
        }
    }

    static void draw(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light,
                     float fill, boolean detailed, int links) {
        if (fill <= 0) return;
        boolean open = (links & UPPER) != 0;
        float low = (links & LOWER) == 0 ? .127f : 0;
        float top = open ? 1 : ReserveGlass.height(fill);
        float line = Math.max(low, top - (detailed && !open ? .019f : 0));
        for (int i = 0; i < 8; i++) {
            if ((eye.x() - .5) * NX[i] + (eye.z() - .5) * NZ[i] <= R) continue;
            if (line > low)
                face(pose, out, light, i, low, line, (i & 1) == 0 ? 0xFF246E98 : 0xFF368EB0);
            if (line < top) face(pose, out, light, i, line, top, 0xFF79C2CE);
        }
        if (!open && eye.y() > top) {
            lid(pose, out, light, top, true);
            if (detailed) {
                LiquidMesh.cap(pose,out,light,.34f,top+.001f,.29f,.49f,.313f,0xFF8BCCD4);
                LiquidMesh.cap(pose,out,light,.53f,top+.001f,.29f,.573f,.313f,0xFFBBE1DF);
            }
        }
        if (low > 0 && eye.y() < low) lid(pose, out, light, low, false);
        if (!detailed || open) return;
        float y = Math.clamp(top, .164f, .836f);
        // Clamped float shoes sit outside the window. At the stops the
        // waterline itself, not an extrapolated pointer, shows exact fill.
        for (int i = 0; i < 8; i += 2) {
            if ((eye.x() - .5) * NX[i] + (eye.z() - .5) * NZ[i] <= R) continue;
            float x = .5f + NX[i] * .336f + NZ[i] * .145f;
            float z = .5f + NZ[i] * .336f - NX[i] * .145f;
            float w = i % 4 == 0 ? .045f : .019f, d = i % 4 == 0 ? .019f : .045f;
            LiquidMesh.solid(eye, pose, out, light,x-w,y-.023f,z-d,x+w,y+.023f,z+d,
                    0xFFDAB380,0xFFBC7F48,0xFF795033);
        }
    }

    private static void lid(PoseStack.Pose pose, VertexConsumer out, int light, float y, boolean up) {
        int colour = up ? 0xFF4AA4BB : 0xFF1B4768;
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
