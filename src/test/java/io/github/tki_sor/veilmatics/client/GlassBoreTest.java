package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Direction;

/// Count actual submitted vertices, not an estimate from the branch count. The independent
/// occupancy oracle samples every open interval between a hub edge, a port and the free surface.
public final class GlassBoreTest {
    private GlassBoreTest() {}

    public static void main(String[] args) {
        var capture = new Capture();
        var pose = new PoseStack().last();
        int runs = 0, before = 0, after = 0;
        for (int view = 0; view < 8; view++) {
            capture.ox = (view&1) == 0 ? -1 : 1;
            capture.oy = (view&2) == 0 ? -1 : 1;
            capture.oz = (view&4) == 0 ? -1 : 1;
            for (var r : new float[] {.01f,.09f,3f/32}) {
                for (int ports = 0; ports < 64; ports++) {
                    for (var surface : new float[] {-.5f,-.25f,-r-.001f,-r,-r/2,0f,r/2,r,r+.001f,.25f,.5f}) {
                        capture.clear();
                        GlassBore.draw(pose, capture, 0, ports, capture.ox,capture.oy,capture.oz, r, surface, 0,0,0);
                        check(capture.vertices % 12 == 0, ports, surface);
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
                            check(capture.vertices == 12 * (segments - longest), ports, surface);
                            before += segments * 24;
                            after += capture.vertices;
                        }
                        runs++;
                    }
                }
            }
            shrunk(capture, pose, false);
            shrunk(capture, pose, true);
        }
        axial(capture, pose);
        pressure(capture,pose);
        LiquidRibbonTest.run();
        System.out.println("Glass: " + runs + " level/port combinations; straight 72 -> 24 -> 12; 8 views of all 63 full bodies "
                + before + " -> " + after + " vertices");
    }

    private static void axial(Capture capture, PoseStack.Pose pose) {
        for (Direction face : Direction.values()) {
            capture.clear();
            capture.ox = face.getStepX();
            capture.oy = face.getStepY();
            capture.oz = face.getStepZ();
            GlassBore.draw(pose,capture,0,48,capture.ox,capture.oy,capture.oz,.09f,.5f,0,0,0);
            check(capture.vertices == 4, face.ordinal(), .5f);
        }
    }

    private static void shrunk(Capture capture,PoseStack.Pose pose,boolean held) {
        for (int ports=1; ports<64; ports++) for (int mask=0; mask<64; mask++) {
            int small = ports & mask;
            if (small==ports) continue;
            int widths = 0;
            for (int i=0; i<6; i++) if ((ports & 1<<i) != 0)
                widths |= ((small&1<<i)!=0 ? 11 : 31) << (i*5);
            capture.clear();
            GlassBore.pulse(pose,capture,0,ports,capture.ox,capture.oy,capture.oz,
                    GlassHighlight.RADIUS,widths,31,held,WaterInk.moving(false,held,31));
            for (Direction face : Direction.values()) {
                int bit = 1<<face.ordinal();
                var tip = PipeProfile.vector(face).scale(.31);
                if (!held && (small & bit) != 0 && face.getAxis().isHorizontal()) {
                    var suspended = tip;
                    tip = tip.add(0,-ReserveGlass.RADIUS,0);
                    for (var box : capture.boxes)
                        check(!box.covers((float)suspended.x,0,(float)suspended.z),ports,mask);
                }
                var side = PipeProfile.plane(face,0).u().scale(.075);
                for (int probe = 0; probe < 2; probe++) {
                    var p = probe==0 ? tip : tip.add(side);
                    int hits = 0;
                    for (var b:capture.boxes) if (b.covers((float)p.x,(float)p.y,(float)p.z)) hits++;
                    check(hits == ((bit & ports)!=0 && (held || probe==0 || (bit&small)==0) ? 1 : 0),ports,mask);
                }
            }
        }
    }

    private static void pressure(Capture capture,PoseStack.Pose pose) {
        capture.ox = capture.oy = capture.oz = 1;
        float base = ReserveGlass.RADIUS;
        int cases = 0;
        for (int shape = 1; shape < 64; shape++) {
            boolean riser = (shape & 1 << Direction.UP.ordinal()) != 0;
            check(!WaterInk.full(shape, base-.001f),shape,0);
            check(WaterInk.full(shape, base) == !riser,shape,0);
            check(WaterInk.full(shape,.5f),shape,0);
            float prev = base;
            for (int level = 1; level <= 31; level++) {
                float r = WaterInk.radius(level,true);
                check(r > prev && r <= GlassHighlight.RADIUS,shape,level);
                prev = r;
                int widths = 0;
                for (int i=0; i<6; i++) if ((shape & 1<<i) != 0) widths |= level << (5*i);
                capture.clear();
                var ink = WaterInk.moving(false,true,level);
                GlassBore.pulse(pose,capture,0,shape,1,1,1,r,widths,level,true,ink);
                for (Direction side : Direction.values()) {
                    var centre = PipeProfile.vector(side).scale(.24);
                    var edge = centre.add(PipeProfile.plane(side,0).u().scale(base-.00001f));
                    int count = 0;
                    for (var box : capture.boxes)
                        if (box.covers((float)edge.x,(float)edge.y,(float)edge.z)) count++;
                    check(count == (connected(shape,side) ? 1 : 0),shape,level);
                }
                cases++;
            }
        }
        check(WaterInk.moving(false,true,1)==WaterInk.STILL,0,0);
        check(WaterInk.moving(true,false,1)==WaterInk.LAVA,0,0);
        System.out.println("Pressure film: "+cases+" arm/width cases keep the full waterline under braking");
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
        int vertices, ox, oy, oz;
        float x0, y0, z0, x1, y1, z1;
        void clear() { boxes.clear(); vertices = 0; }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            x -= ox; y -= oy; z -= oz;
            if (vertices % 12 == 0) {
                x0 = x1 = x;
                y0 = y1 = y;
                z0 = z1 = z;
            }
            x0 = Math.min(x0, x); x1 = Math.max(x1, x);
            y0 = Math.min(y0, y); y1 = Math.max(y1, y);
            z0 = Math.min(z0, z); z1 = Math.max(z1, z);
            if (++vertices % 12 == 0) {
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
        @Override public VertexConsumer setNormal(float x, float y, float z) {
            if (x * ox + y * oy + z * oz != -1) throw new AssertionError("Hidden face");
            return this;
        }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }
}
