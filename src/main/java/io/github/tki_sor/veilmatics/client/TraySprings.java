package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.TransferTrayEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/// Pressure plates on the bare transfer tray only. A loaded jig and a locator
/// use their own lifting mechanism. No scrolling light or timer when idle.
final class TraySprings {
    private TraySprings() {}

    /// Nine 6-bit signed strokes fit in a single immutable render snapshot.
    static long snapshot(TransferTrayEntity tray, long now, float partial) {
        if (WorkshopMotion.reduced()) return 0;
        long strokes = 0;
        for (int i = 0; i < TransferTrayEntity.SLOTS; i++) {
            int travel = Math.round(31 * tray.contact(i, now, partial));
            strokes |= (travel & 63L) << (6 * i);
        }
        return strokes;
    }

    private static float remaining(long strokes, int i) {
        int v = (int)(strokes >>> (6 * i)) & 63;
        return (v >= 32 ? v - 64 : v) / 31F;
    }

    private static float height(int pile, float remaining) {
        float travel = Math.min(1, Math.abs(remaining) * 1.6F);
        return 3.32F + pile * .58F - Math.copySign(1.08F * travel * (1 - travel), remaining);
    }

    static float seat(int pile, long strokes, int index) {
        float t = remaining(strokes, index);
        float drop = Math.max(0, (t - .625F) / .375F);
        return height(pile, t) + .06F + .86F * drop * drop;
    }

    static void draw(PoseStack poses, SubmitNodeCollector out, int world, SolidView eye,
                     int heights, long strokes, boolean near) {
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, mesh) -> {
            for (int i = 0; i < TransferTrayEntity.SLOTS; i++) {
                int pile = (heights >> (2 * i)) & 3;
                if (pile == 0) continue;
                float x = (i % 3 - 1) * 4, z = (i / 3 - 1) * 4;
                float move = remaining(strokes, i);
                float h = height(pile, move);
                var lens = (pile == 3 ? RunLight.FULL : move > 0 ? RunLight.WORK :
                        pile == 2 ? RunLight.IDLE : RunLight.OFF).still();
                if (near || eye.y() <= h)
                    LiquidMesh.solid(eye, m, mesh, world, x-1.76F,3F,z-1.76F, x+1.76F,h,z+1.76F,
                            0xff334d58,0xff254151,0xff142b37);
                else LiquidMesh.cap(m, mesh, world, x-1.76F,h,z-1.76F,x+1.76F,z+1.76F,
                            pile == 1 ? 0xff405960 : 0xff597176);
                if (near)
                    LiquidMesh.solid(eye, m, mesh, lens.light(world), x-1.65F,h-.45F,z+1.46F,
                            x+1.65F,h+.08F,z+1.82F, lens.top(),lens.side(),lens.shade());
                else if (eye.y() > h)
                    LiquidMesh.cap(m,mesh,lens.light(world),x-1.65F,h+.09F,z+.9F,
                            x+1.65F,z+1.82F,lens.top());
            }
            if (heights == (1 << (2 * TransferTrayEntity.SLOTS)) - 1) {
                var full = RunLight.FULL.still();
                LiquidMesh.solid(eye,m,mesh,full.light(world),-3.5F,4F,6.54F,3.5F,4.33F,7.54F,
                        full.top(),full.side(),full.shade());
            }
        });
    }
}
