package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// A moving glint belongs to a continuous length of liquid, not to an individual block.
/// Each of a voxel's six neighbours has the opposite parity, including across a corner.
/// This synchronises the two halves of a moving mark without sending any route offsets.
final class GlassHighlight {
    private static final Direction[] SIDES = Direction.values();
    private static final int PORTS = 63;
    static final int HEAT = 1 << 12;
    static final float WIDTH = 3f / 32;

    private GlassHighlight() {}

    static int flags(int active, int route, boolean hot) {
        return active | GlassTransit.entering(route) << 6 | (hot ? HEAT : 0)
                | GlassTransit.opposing(route) << 13;
    }

    /// The same marker travels through two blocks every 32 ticks. Keep an exact
    /// sub-tick fraction on long-running worlds and on either side of a chunk edge.
    static float phase(long tick, float partial, BlockPos pos) {
        int odd = (pos.getX() ^ pos.getY() ^ pos.getZ()) & 1;
        return (((tick & 31) ^ (odd << 4)) + partial) / 16f;
    }

    static void draw(PoseStack.Pose pose, VertexConsumer output, int light, int flags,
                     float x, float y, float z, float r, float phase) {
        if (phase <= 0 || phase >= 1 + WIDTH) return;
        int arms = (flags & PORTS) & ~(flags >>> 13);
        if (arms == 0) return;
        int incoming = arms & (flags >>> 6);
        int outgoing = arms & ~incoming;
        float tail = Math.max(0, phase - WIDTH) - .5f;
        float head = Math.min(1, phase) - .5f;
        if (tail >= head) return;
        boolean hot = (flags & HEAT) != 0;
        int hi = hot ? 0xFFFFF194 : 0xFFB3FBFF;
        int mid = hot ? 0xFFFFB93E : 0xFF4EE1FF;
        int lo = hot ? 0xFFF3611A : 0xFF158DDE;
        if (Integer.bitCount(outgoing) == 1) {
            var side = SIDES[Integer.numberOfTrailingZeros(outgoing)];
            if (incoming == 1 << side.getOpposite().ordinal()) {
                // A straight passage has no central ferrule. Never blink out at its midpoint.
                arm(pose, output, light, side, x,y,z, r + .004f, tail,head, hi,mid,lo);
                return;
            }
        }
        // Keep bends and splitters outside the copper collar. Suppress only disputed arms.
        while (arms != 0) {
            int i = Integer.numberOfTrailingZeros(arms);
            arms &= arms - 1;
            boolean enter = (incoming & (1 << i)) != 0;
            float a = Math.max(r, enter ? -head : tail);
            float b = enter ? -tail : head;
            if (b > a) arm(pose, output, light, SIDES[i], x,y,z, r + .004f, a,b, hi,mid,lo);
        }
    }

    private static void arm(PoseStack.Pose pose, VertexConsumer output, int light, Direction side,
                            float x, float y, float z, float r, float a, float b, int hi, int mid, int lo) {
        int dx = side.getStepX(), dy = side.getStepY(), dz = side.getStepZ();
        LiquidMesh.volume(pose, output, light,
                x + (dx == 0 ? -r : dx > 0 ? a : -b),
                y + (dy == 0 ? -r : dy > 0 ? a : -b),
                z + (dz == 0 ? -r : dz > 0 ? a : -b),
                x + (dx == 0 ? r : dx > 0 ? b : -a),
                y + (dy == 0 ? r : dy > 0 ? b : -a),
                z + (dz == 0 ? r : dz > 0 ? b : -a), hi, mid, lo);
    }
}
