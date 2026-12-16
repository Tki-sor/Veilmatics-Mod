package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;

/// The centre and both arms of a run share one cuboid. At a junction the longest axis wins;
/// the remaining arms terminate exactly against it. Coordinates are camera-relative;
/// the opaque core can skip its far walls. The translucent shell is separate.
final class GlassBore {
    private static final int DOWN = 1 << Direction.DOWN.ordinal(), UP = 1 << Direction.UP.ordinal();
    private static final int NORTH = 1 << Direction.NORTH.ordinal(), SOUTH = 1 << Direction.SOUTH.ordinal();
    private static final int WEST = 1 << Direction.WEST.ordinal(), EAST = 1 << Direction.EAST.ordinal();

    private GlassBore() {}

    static int straightAxis(int ports) {
        if (ports == (WEST | EAST)) return 0;
        if (ports == (DOWN | UP)) return 1;
        return ports == (NORTH | SOUTH) ? 2 : -1;
    }

    /// Identically lit glass sleeves share one continuous opaque core. Keep
    /// the highlights on the individual sleeves so their clocks never jump.
    static void span(PoseStack.Pose pose, VertexConsumer out, int light, float r, float surface, WaterInk ink,
                     float x, float y, float z, float endX, float endY, float endZ) {
        if (y == endY) y = endY = y + WaterInk.settle(r);
        float rx = x == endX ? r : .5f, ry = y == endY ? r : .5f, rz = z == endZ ? r : .5f;
        if (surface <= -ry) return;
        LiquidMesh.solid(SolidView.RELATIVE, pose, out, light,
                Math.min(x,endX)-rx, Math.min(y,endY)-ry, Math.min(z,endZ)-rz,
                Math.max(x,endX)+rx, Math.max(y,endY)+Math.min(ry,surface), Math.max(z,endZ)+rz,
                ink.roof(), ink.wall(), ink.base());
    }

    /// Only the arms which are really moving at full width continue through
    /// the bore. A decaying leg at a tee must not inherit the live leg's radius.
    static void pulse(PoseStack.Pose pose, VertexConsumer out, int light, int ports,
                      float x, float y, float z, float r, int widths, int widest, boolean held, WaterInk ink) {
        int smaller = 0;
        for (int bits = ports; bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            if ((widths >>> (i*5) & 31) < widest) smaller |= 1 << i;
        }
        float centre = y + WaterInk.settle(r);
        body(pose,out,light,ports & ~smaller,x,y,z,r,centre,.5f,ink.roof(),ink.wall(),ink.base());
        for (; smaller != 0; smaller &= smaller-1) {
            int index = Integer.numberOfTrailingZeros(smaller);
            int strength = widths >>> (index*5) & 31;
            // A pressurised, non-moving arm meets the live centre exactly
            // once. Its radius and paint stay at the reserve waterline.
            if (strength == 0 && !held) continue;
            float leg = WaterInk.radius(strength,held);
            var tone = WaterInk.moving(ink == WaterInk.LAVA,held,strength);
            var face = PipeProfile.FACES[index];
            float liquid = y + WaterInk.settle(leg);
            int a = face.getStepX(), b = face.getStepY(), c = face.getStepZ();
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light,
                    x + (a == 0 ? -leg : a > 0 ? r : -.5f),
                    b == 0 ? liquid-leg : b > 0 ? centre+r : y-.5f,
                    z + (c == 0 ? -leg : c > 0 ? r : -.5f),
                    x + (a == 0 ? leg : a > 0 ? .5f : -r),
                    b == 0 ? liquid+leg : b > 0 ? y+.5f : centre-r,
                    z + (c == 0 ? leg : c > 0 ? .5f : -r), tone.roof(),tone.wall(),tone.base());
        }
    }

    static void draw(PoseStack.Pose pose, VertexConsumer out, int light, int ports,
                     float x, float y, float z, float r, float surface, int top, int side, int bottom) {
        body(pose,out,light,ports,x,y,z,r,y,surface,top,side,bottom);
    }

    private static void body(PoseStack.Pose pose, VertexConsumer out, int light, int ports, float x, float y, float z,
                             float r, float centre, float surface, int top, int side, int bottom) {
        float foot = (ports & DOWN) == 0 ? centre-r : y-.5f;
        float head = Math.min(y+surface,(ports & UP) == 0 ? centre+r : y+.5f);
        if (head <= foot) return;
        float l = x - r, h = x + r, n = z - r, s = z + r;
        float low = centre - r, high = Math.min(head, centre + r);
        if (head <= low) {
            // A tank level below this junction can wet the riser without wetting the tee.
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, l,foot,n, h,head,s, top,side,bottom);
            return;
        }
        float west = (ports & WEST) == 0 ? l : x - .5f;
        float east = (ports & EAST) == 0 ? h : x + .5f;
        float north = (ports & NORTH) == 0 ? n : z - .5f;
        float south = (ports & SOUTH) == 0 ? s : z + .5f;

        int ax = Integer.bitCount(ports & (WEST | EAST));
        int az = Integer.bitCount(ports & (NORTH | SOUTH));
        int ay = (foot < low ? 1 : 0) + (head > high ? 1 : 0);
        if (ax >= ay && ax >= az) {
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, west,low,n, east,high,s, top,side,bottom);
            west = l;
            east = h;
        } else if (az >= ay) {
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, l,low,north, h,high,south, top,side,bottom);
            north = n;
            south = s;
        } else {
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, l,foot,n, h,head,s, top,side,bottom);
            foot = low;
            head = high;
        }
        if (west < l) LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, west,low,n, l,high,s, top,side,bottom);
        if (east > h) LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, h,low,n, east,high,s, top,side,bottom);
        if (north < n) LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, l,low,north, h,high,n, top,side,bottom);
        if (south > s) LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, l,low,s, h,high,south, top,side,bottom);
        if (foot < low) LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, l,foot,n, h,low,s, top,side,bottom);
        if (head > high) LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, l,high,n, h,head,s, top,side,bottom);
    }
}
