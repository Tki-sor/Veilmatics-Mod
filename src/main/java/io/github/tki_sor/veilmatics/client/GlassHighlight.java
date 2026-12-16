package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.GlassFilm;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;

/// Transport marks have a wavelength of two cells. Adjacent cells have opposite
/// parity so a mark does not restart on the other side of a seam or a chunk.
final class GlassHighlight {
    static final int HEAT = 1 << 12;
    static final int HELD = 1 << 26;
    static final int JOINED_RIM = 1 << 28;
    static final float RADIUS = 3f / 32;

    private GlassHighlight() {}

    static int flags(int active, int route, boolean hot) {
        return active | GlassTransit.entering(route) << 6 | (hot ? HEAT : 0)
                | GlassTransit.opposing(route) << 13;
    }

    static void draw(PoseStack.Pose pose, VertexConsumer output, int light, int flags,
                     float x, float y, float z, int widths, int rates, int brakes, long offsets, long tick, float partial) {
        int shape = flags >>> 19 & 63;
        if ((flags & SaddleGlass.ARCH) != 0) shape |= 64;
        int incoming = flags >>> 6 & 63;
        int odd = flags >>> 25 & 1;
        boolean hot = (flags & HEAT) != 0;
        boolean held = (flags & HELD) != 0;
        float distance = x*x + y*y + z*z;
        if (distance >= 34*34) return;
        int arms = (flags & 63) & ~(flags >>> 13);
        for (; arms != 0; arms &= arms - 1) {
            int i = Integer.numberOfTrailingZeros(arms);
            int speed = rates >>> (3*i) & 7;
            if (speed == 0) continue;
            int width = widths >>> (5*i) & 31;
            if (width < 8) continue;
            int brake = brakes >>> (3*i) & 7;
            int offset = (int) (offsets >>> (i * 8)) & 255;
            float head = GlassFilm.phase(tick,partial,odd,speed,brake,hot,offset);
            boolean entering = (incoming & 1 << i) != 0;
            LiquidRibbon.draw(pose,output,light,shape,i,entering,x,y,z,
                    WaterInk.radius(width,held),distance,WaterInk.moving(hot,held,width),head,speed,(flags & JOINED_RIM) == 0);
        }
    }
}
