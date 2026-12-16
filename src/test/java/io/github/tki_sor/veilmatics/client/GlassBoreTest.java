package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// Count actual submitted vertices, not an estimate from the branch count. The independent
/// occupancy oracle samples every open interval between a hub edge, a port and the free surface.
public final class GlassBoreTest {
    private GlassBoreTest() {}

    public static void main(String[] args) {
        var capture = new Capture();
        var pose = new PoseStack().last();
        int runs = 0, before = 0, after = 0;
        for (var r : new float[] {.01f,.09f,3f/32}) {
            for (int ports = 0; ports < 64; ports++) {
                for (var surface : new float[] {-.5f,-.25f,-r-.001f,-r,-r/2,0f,r/2,r,r+.001f,.25f,.5f}) {
                    capture.clear();
                    GlassBore.draw(pose, capture, 0, ports, 0,0,0, r, surface, 0,0,0);
                    check(capture.vertices % 24 == 0, ports, surface);
                    float[] cuts = {-.5f,-r,r,.5f,surface};
                    Arrays.sort(cuts);
                    for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                        float u = x * (.5f + r) * .5f, w = z * (.5f + r) * .5f;
                        for (int y = 1; y < cuts.length; y++) {
                            if (cuts[y] <= cuts[y-1]) continue;
                            float v = (cuts[y] + cuts[y-1]) * .5f;
                            int hit = 0;
                            for (var b : capture.boxes) if (b.covers(u,v,w)) hit++;
                            check(hit == (expected(ports, r, surface, u, v, w) ? 1 : 0), ports, surface);
                        }
                    }
                    if (surface == .5f && r == 3f/32 && ports != 0) {
                        int segments = 1 + Integer.bitCount(ports);
                        int longest = Math.max(Integer.bitCount(ports & 3),
                                Math.max(Integer.bitCount(ports & 12), Integer.bitCount(ports & 48)));
                        check(capture.vertices == 24 * (segments - longest), ports, surface);
                        before += segments * 24;
                        after += capture.vertices;
                    }
                    runs++;
                }
            }
        }
        checkMark(capture, pose);
        checkJunctions(capture, pose);
        System.out.println("Glass: " + runs + " level/port combinations; straight 72 -> 24; all 63 full bodies "
                + before + " -> " + after + " vertices");
    }

    /// A stripe crossing a boundary is clipped in both cells without gaining or losing length.
    /// Sample every arm at 1/8-tick intervals, including the centreline and negative coordinates.
    private static void checkMark(Capture capture, PoseStack.Pose pose) {
        int total = 0;
        for (var side : Direction.values()) {
            var back = side.getOpposite();
            int outlet = 1 << side.ordinal();
            int ports = outlet | 1 << back.ordinal();
            int route = GlassTransit.route(back.ordinal(), outlet, false);
            int reverse = GlassTransit.route(back.ordinal(), outlet, true);
            for (int i = 0; i < 256; i++) {
                float length = 0;
                for (int n = -32; n < 32; n++) {
                    var pos = BlockPos.ZERO.relative(side, n);
                    float phase = GlassHighlight.phase((1L << 46) + i / 8, (i & 7) * .125f, pos);
                    int flags = GlassHighlight.flags(ports, route, (i & 1) != 0);
                    capture.clear();
                    GlassHighlight.draw(pose, capture, 0, flags, 0,0,0, .09375f, phase);
                    float mark = i / 128f + (n & 1);
                    if (mark >= 2) mark -= 2;
                    float lo = Math.max(0, mark - GlassHighlight.WIDTH);
                    float hi = Math.min(1, mark);
                    check(capture.vertices == (hi <= lo ? 0 : 24), ports, phase);
                    if (hi > lo) {
                        var body = capture.boxes.getFirst();
                        float a = .5f - body.edge(back);
                        float b = .5f + body.edge(side);
                        check(a == lo && b == hi, ports, phase);
                        length += b - a;
                    }
                    total += capture.vertices;
                    // Neither opposing deliveries nor an inactive arm may imply a direction.
                    capture.clear();
                    int disputed = GlassHighlight.flags(ports, route | reverse, false);
                    GlassHighlight.draw(pose, capture, 0, disputed, 0,0,0, .09375f, phase);
                    check(capture.vertices == 0, ports, phase);
                }
                check(length == 32 * GlassHighlight.WIDTH, ports, i);
            }
        }
        System.out.println("Sight-glass marks: six directions x 64 spans x 256 frames; " + total + " vertices");
    }

    /// A real tee can receive two opposing transfers and lose another branch between
    /// extraction and the next frame. Decode the geometry instead of reading packed flags.
    private static void checkJunctions(Capture capture, PoseStack.Pose pose) {
        var sides = Direction.values();
        int samples = 0;
        for (int in = 0; in < 64; in++) for (int out = 0; out < 64; out++) {
            int route = GlassTransit.route(6, out, false) | GlassTransit.route(6, in, true);
            for (int ports = 0; ports < 64; ports++) {
                int active = GlassTransit.arms(route) & ports;
                int flags = GlassHighlight.flags(active, route, (ports & 1) != 0);
                for (int pass = 0; pass < 2; pass++) {
                    float phase = pass == 0 ? .25f : .75f;
                    float tip = pass == 0 ? .25f + GlassHighlight.WIDTH : .25f;
                    capture.clear();
                    GlassHighlight.draw(pose, capture, 0, flags, 0,0,0, 3f/32, phase);
                    int seen = 0;
                    for (var box : capture.boxes) {
                        int arm = 0;
                        for (var side : sides) {
                            if (box.edge(side) <= .125f) continue;
                            check(box.edge(side) == tip && arm == 0, flags, phase);
                            arm = 1 << side.ordinal();
                        }
                        check(arm != 0 && (seen & arm) == 0, flags, phase);
                        seen |= arm;
                    }
                    int certain = pass == 0 ? in & ~out : out & ~in;
                    check(seen == (certain & ports), flags, phase);
                    samples++;
                }
            }
        }
        System.out.println("Sight-glass junctions: " + samples + " inlet/outlet/attachment samples");
    }

    private static void check(boolean valid, int mask, float surface) {
        if (!valid) throw new AssertionError("ports=" + mask + ", level=" + surface);
    }

    private static boolean expected(int ports, float r, float surface, float x, float y, float z) {
        if (y > surface) return false;
        boolean a = Math.abs(x) > r, b = Math.abs(y) > r, c = Math.abs(z) > r;
        if (a) return !b && !c && connected(ports, x < 0 ? Direction.WEST : Direction.EAST);
        if (b) return !c && connected(ports, y < 0 ? Direction.DOWN : Direction.UP);
        return !c || connected(ports, z < 0 ? Direction.NORTH : Direction.SOUTH);
    }

    private static boolean connected(int ports, Direction face) { return (ports & 1 << face.ordinal()) != 0; }

    private record Box(float x0, float y0, float z0, float x1, float y1, float z1) {
        float edge(Direction face) {
            return switch (face) {
                case DOWN -> -y0;
                case UP -> y1;
                case NORTH -> -z0;
                case SOUTH -> z1;
                case WEST -> -x0;
                case EAST -> x1;
            };
        }
        boolean covers(float x, float y, float z) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
        }
    }

    private static final class Capture implements VertexConsumer {
        final List<Box> boxes = new ArrayList<>();
        int vertices;
        float x0, y0, z0, x1, y1, z1;
        void clear() { boxes.clear(); vertices = 0; }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            if (vertices % 24 == 0) {
                x0 = x1 = x;
                y0 = y1 = y;
                z0 = z1 = z;
            }
            x0 = Math.min(x0, x); x1 = Math.max(x1, x);
            y0 = Math.min(y0, y); y1 = Math.max(y1, y);
            z0 = Math.min(z0, z); z1 = Math.max(z1, z);
            if (++vertices % 24 == 0) {
                if (x1 <= x0 || y1 <= y0 || z1 <= z0 || x0 < -.5 || x1 > .5 || y0 < -.5 || y1 > .5
                        || z0 < -.5 || z1 > .5) throw new AssertionError("invalid bore");
                boxes.add(new Box(x0,y0,z0,x1,y1,z1));
            }
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setColor(int color) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setUv3(float u, float v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }
}
