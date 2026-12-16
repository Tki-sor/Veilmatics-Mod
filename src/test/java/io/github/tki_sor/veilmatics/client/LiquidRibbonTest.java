package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/// Check the actual submitted quads, including mark length at the midpoint,
/// mirrored cells at negative coordinates and a branch removed between frames.
final class LiquidRibbonTest implements VertexConsumer {
    private static final int FULL = (1 << 30)-1;
    private static final int ONE = ((1<<18)-1)/7;
    private static final Direction[] FACES = Direction.values();
    private final PoseStack.Pose pose = new PoseStack().last();
    private final Vec3[] quad = new Vec3[4];
    private float x,y,z;
    private int vertices, seen;
    private float length, minimum, maximum;
    private Direction axis;
    private PipeProfile.Bend bend;
    private boolean junction;
    private static final float EPS = .00001f;

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }
    private void clear() {
        length = 0;
        minimum = 1;
        maximum = 0;
        seen = vertices = 0;
    }
    @Override public VertexConsumer addVertex(float a,float b,float c) {
        Vec3 p = new Vec3(a-x,b-y,c-z);
        check(Math.abs(p.x) <= .5+EPS && Math.abs(p.y) <= .5+EPS && Math.abs(p.z) <= .5+EPS,"mark passed block edge");
        if (bend != null) {
            double l = p.dot(bend.d().u()), r = p.dot(bend.a().u());
            double radial = Math.min(Math.min(l,r),(l+r-2.5/16)/Math.sqrt(2));
            double transverse = p.dot(bend.a().v());
            check(Math.abs(radial) < .097 && Math.abs(transverse) < .097,"mark outside a mitre");
        }
        quad[vertices++ & 3] = p;
        return this;
    }
    @Override public VertexConsumer setNormal(float a, float b, float c) {
        if ((vertices & 3) != 0) return this;
        var normal = quad[1].subtract(quad[0]).cross(quad[3].subtract(quad[0]));
        check(normal.dot(new Vec3(a,b,c)) > 0,"degenerate or back-facing ribbon");
        if (axis != null) {
            float p = longitudinal(quad[0]), q = longitudinal(quad[2]);
            length += Math.abs(p-q);
            minimum = Math.min(minimum,Math.min(p,q));
            maximum = Math.max(maximum,Math.max(p,q));
        } else if (junction) {
            int leg = 0;
            for (Direction dir : FACES) {
                var v = PipeProfile.vector(dir);
                for (var point : quad) if (point.dot(v) > .12) leg |= PipeProfile.bit(dir);
            }
            check(Integer.bitCount(leg) == 1,"ribbon crosses adjacent arm");
            seen |= leg;
        }
        return this;
    }

    private float longitudinal(Vec3 p) {
        return (float)(.5 + p.x*axis.getStepX() + p.y*axis.getStepY() + p.z*axis.getStepZ());
    }
    @Override public VertexConsumer setColor(int r,int g,int b,int a) { return this; }
    @Override public VertexConsumer setColor(int color) { return this; }
    @Override public VertexConsumer setUv(float u,float v) { return this; }
    @Override public VertexConsumer setUv1(int u,int v) { return this; }
    @Override public VertexConsumer setUv2(int u,int v) { return this; }
    @Override public VertexConsumer setUv3(float u,float v) { return this; }
    @Override public VertexConsumer setLineWidth(float width) { return this; }

    private void seams() {
        long day = 1L << 46;
        int samples = 0;
        for (Direction d : FACES) {
            axis = d;
            boolean vertical = d.getAxis().isVertical();
            x = vertical ? -26 : 0;
            y = vertical ? 0 : -26;
            z = 0;
            int forward = PipeProfile.bit(d), ports = forward | PipeProfile.bit(d.getOpposite());
            int route = GlassTransit.route(d.getOpposite().ordinal(),forward,false);
            int reversed = GlassTransit.route(d.getOpposite().ordinal(),forward,true);
            for (int speed = 1; speed <= 4; speed++) for (int hot = 0; hot < 2; hot++) {
                int flags = GlassHighlight.flags(ports,route,hot==1) | ports << 19;
                int ticks = new int[]{0,36,26,19,14}[speed]+7*hot;
                float size = (.106f+.020f*speed)*(hot == 1 ? 1.28f : 1);
                for (int i=0; i<16*ticks; i++) {
                    float total = 0, partial = i%8 * .125f;
                    long tick = day + i/8;
                    for (int n=-32; n<32; n++) {
                        int odd = n & 1;
                        float head = ((tick%(2*ticks))+partial)/ticks + odd;
                        if (head >= 2) head -= 2;
                        clear();
                        GlassHighlight.draw(pose,this,0,flags | odd<<25,x,y,z,FULL,ONE*speed,0,0,tick,partial);
                        float lo = Math.max(0,head-size), hi = Math.min(1,head);
                        check(Math.abs(Math.max(0,hi-lo)-length) < EPS,"stripe gap at centre or boundary");
                        check(length <= EPS || Math.abs(minimum-lo)+Math.abs(maximum-hi)<EPS,"stripe reversed");
                        total += length;
                        clear();
                        int opposed = GlassHighlight.flags(ports,route|reversed,false);
                        GlassHighlight.draw(pose,this,0,opposed,x,y,z,FULL,ONE*speed,0,0,tick,partial);
                        check(vertices == 0,"conflicting direction");
                        samples++;
                    }
                    check(Math.abs(total-32*size)<.001,"growth across seams");
                }
            }
        }
        axis = null;
        System.out.println(samples+" adjacent film samples including negative coordinates, four speeds, water and lava");
    }

    private void junctions() {
        x=y=z=-16;
        junction=true;
        int samples=0;
        for (int in=0; in<64; in++) for (int out=0; out<64; out++) {
            int route = GlassTransit.route(6,out,false) | GlassTransit.route(6,in,true);
            for (int ports=0; ports<64; ports++) {
                int active = GlassTransit.arms(route)&ports;
                int flags = GlassHighlight.flags(active,route,false);
                for (int pass=0; pass<2; pass++) {
                    clear();
                    GlassHighlight.draw(pose,this,0,flags,x,y,z,FULL,ONE,0,0,pass==0 ? 9 : 27,0);
                    int certain = pass==0 ? in & ~out : out & ~in;
                    check(seen == (certain&ports),"stale or ambiguous outlet");
                    samples++;
                }
            }
        }
        junction=false;
        System.out.println(samples+" junction mask/direction checks");
    }

    private void turns() {
        var bore = new MitredBore();
        int samples=0;
        for (int ports=0; ports<64; ports++) {
            bend = PipeProfile.bend(ports);
            if (bend == null) continue;
            for (int view=0; view<8; view++) {
                x=(view&1)==0 ? -4 : 4;
                y=(view&2)==0 ? -7 : 7;
                z=(view&4)==0 ? -5 : 5;
                for (int i=0; i<512; i++) {
                    int route = GlassTransit.route(bend.first().ordinal(),PipeProfile.bit(bend.last()),i>=256);
                    int flags = GlassHighlight.flags(ports,route,(i&1)!=0) | ports<<19;
                    clear();
                    GlassHighlight.draw(pose,this,0,flags,x,y,z,FULL,ONE*(1+i%4),ONE*(i%8),0,i,.25f);
                    check(vertices>0 && vertices%4 == 0,"missing near film");
                    if (i < 30) {
                        int width = i+1;
                        clear();
                        LiquidRibbon.flow(bore,pose,this,0,bend,x,y,z,width,false,0,1,WaterInk.moving(false,false,width));
                        check(vertices > 0 && vertices%4 == 0,"missing low-pressure elbow");
                        if (width >= 8) {
                            clear();
                            GlassHighlight.draw(pose,this,0,flags,x,y,z,(FULL/31)*width,ONE,0,0,i,.25f);
                            check(vertices > 0 && vertices%4 == 0,"missing low-pressure film");
                        }
                    }
                    samples++;
                }
            }
        }
        System.out.println(samples+" elbow film, shading, bidirectional and braking samples");
    }

    static void run() {
        var check = new LiquidRibbonTest();
        check.seams();
        check.junctions();
        check.turns();
    }
}
