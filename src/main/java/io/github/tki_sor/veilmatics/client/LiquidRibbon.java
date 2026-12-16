package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.PipeProfile.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

/// A narrow film on each visible pane of liquid, not a luminous collar or a particle.
/// One precomputed sweep per face. On a turn, the two halves meet on the bisector
/// of the diagonal and use the exact planes of the steel shell and the inner bore.
final class LiquidRibbon {
    static final int RIM_RANGE = 25 * 25;
    private static final float LIFT = .0026f;
    private static final Pane[][] STRAIGHT = new Pane[6][];
    private static final Pane[][] ARCH = new Pane[6][];
    private static final Pane[][] CURVES = new Pane[64][];

    /// Keep the vertical socket and both mitres fixed. Only the horizontal
    /// outlet eases down to the same sill as the adjoining straight glass.
    private record Landing(Bend bend, Pane[] lips) {}
    private static final Landing[][] LANDINGS = new Landing[64][];
    static {
        for (var face : FACES) {
            Pane[] panes = STRAIGHT[face.ordinal()] = new Pane[4];
            section(panes,0,plane(face,0),plane(face,8),0,.5f);
            if (face.getAxis().isVertical()) continue;
            var bridge = arch(bit(face));
            int step = face == bridge.first() ? -1 : 1;
            int index = step < 0 ? 2 : 3;
            Pane[] ramp = ARCH[face.ordinal()] = new Pane[12];
            Ring centre = bridge.section(index).along(bridge.along(), -step * 2.5);
            float start = 0;
            for (int part = 0; part < 3; part++, index += step) {
                float end = Math.abs(bridge.at(index) - .5f);
                Ring next = bridge.section(index);
                section(ramp, 4 * part, centre, next, start, end);
                centre = next;
                start = end;
            }
        }
        for (int mask = 0; mask < 64; mask++) {
            var curve = bend(mask);
            if (curve == null) continue;
            Pane[] panes = CURVES[mask] = new Pane[16];
            var mid = new Ring(curve.b().centre().lerp(curve.c().centre(),.5),
                    curve.b().u().lerp(curve.c().u(),.5),curve.a().v());
            float split = .5f - MitredBore.knot(1);
            section(panes, 0,mid,curve.b(),0,split);
            section(panes, 4,curve.b(),curve.a(),split,.5f);
            section(panes, 8,mid,curve.c(),0,split);
            section(panes,12,curve.c(),curve.d(),split,.5f);
            if (!curve.first().getAxis().isVertical()) continue;
            Landing[] stops = LANDINGS[mask] = new Landing[32];
            for (int width = 1; width <= 31; width++) {
                float dy = WaterInk.settle(WaterInk.radius(width,false));
                if (dy == 0) break;
                var tip = curve.d().along(vector(Direction.UP),16 * dy);
                var lowered = new Bend(curve.first(),curve.last(),curve.a(),curve.b(),curve.c(),tip);
                var lips = new Pane[4];
                section(lips,0,curve.c(),tip,split,.5f);
                stops[width] = new Landing(lowered,lips);
            }
        }
    }

    private LiquidRibbon() {}

    static void flow(MitredBore bore, PoseStack.Pose pose, VertexConsumer out, int light, Sweep path,
                     float x, float y, float z, int width, boolean held, float lo, float hi, WaterInk tone) {
        float r = WaterInk.radius(width,held);
        float settle = WaterInk.settle(r);
        if (settle != 0 && path instanceof Bend bend && bend.first().getAxis().isVertical())
            path = LANDINGS[bit(bend.first()) | bit(bend.last())][width].bend();
        else y += settle;
        bore.draw(pose,out,light,path,x,y,z,r,.5f,lo,hi,tone.roof(),tone.wall(),tone.base());
    }

    private static void section(Pane[] data, int off, Ring a, Ring b, float start, float end) {
        for (int i = 0; i < 4; i++, a = a.next(), b = b.next()) {
            Vec3 u = a.u();
            Vec3 n = u.cross(b.centre().subtract(a.centre())).normalize();
            if (n.dot(a.v()) < 0) n = n.scale(-1);
            // A global transverse sign also aligns the off-axis glint on the
            // two opposing halves of a straight passage.
            /// On a mirrored bend the two sleeves favour opposite edges.
            /// Follow each sleeve and ease its edge into the bore at the apex.
            boolean mirrored = Math.abs(u.x + u.y + u.z) < 1e-8;
            Vec3 across = mirrored ? b.u() : u;
            boolean flip = across.x + across.y + across.z < 0;
            Vec3 ua = flip ? u.scale(-1) : u;
            Vec3 ub = flip ? b.u().scale(-1) : b.u();
            Vec3 c = a.centre().scale(1./16);
            Vec3 d = b.centre().scale(1./16).subtract(c);
            data[off+i] = new Pane(c,d,ua,ub.subtract(ua),a.v(),b.v().subtract(a.v()),
                    n,start,end,ua.cross(d).dot(n) < 0,mirrored);
        }
    }

    /// The dark edge is a single strip across identically lit glass. Only the
    /// moving marks need local clocks, directions and braking on each side.
    static void joinedRim(PoseStack.Pose pose, VertexConsumer out, int light, int side, float r, WaterInk tone,
                          float x, float y, float z, float ex, float ey, float ez) {
        float cx = (x+ex)*.5f, cy = (y+ey)*.5f, cz = (z+ez)*.5f;
        if (y == ey) cy += WaterInk.settle(r);
        float cells = 1 + Math.abs((ex-x)+(ey-y)+(ez-z));
        float rim = r + LIFT;
        for (var face : STRAIGHT[side]) {
            if (!face.visible(cx,cy,cz,rim)) continue;
            int shade = face.n.y > .3 ? tone.rim() : tone.shadow();
            face.band(pose,out,light,cx,cy,cz,rim,-cells,cells,-.985f*r,-.68f*r,shade,0);
        }
    }

    static void draw(PoseStack.Pose pose, VertexConsumer out, int light, int shape, int side,
                     boolean incoming, float x, float y, float z, int strength, boolean held, float distance,
                     WaterInk tone, float phase, int speed, boolean separateRim) {
        float r = WaterInk.radius(strength,held);
        float shift = WaterInk.settle(r);
        boolean hot = tone == WaterInk.LAVA;
        Pane[] lips = null;
        if (shift != 0 && FACES[side].getAxis().isHorizontal()) {
            var stops = LANDINGS[shape & 63];
            if (stops != null) lips = stops[strength].lips();
            else y += shift;
        }
        var panes = CURVES[shape & 63];
        int offset = 0, count = 8;
        if ((shape & 64) != 0) {
            panes = ARCH[side];
            count = 12;
        } else if (panes == null) {
            panes = STRAIGHT[side];
            count = 4;
        } else if (side != Integer.numberOfTrailingZeros(shape)) offset = 8;
        float rim = r + LIFT;
        float length = (.106f + speed*.020f) * (hot ? 1.28f : 1);
        // Convert a centred two-cell coordinate to a radial interval on this arm.
        // An exposed down leg ends at the lowered tee, not in empty glass.
        float start = FACES[side] == Direction.DOWN && CURVES[shape & 63] == null && (shape & ~3) != 0 ? -shift : 0;
        float a = incoming ? .5f-phase : phase-.5f-length;
        float b = a + length;
        float fleck = incoming ? b + .064f : a - .096f;
        float second = phase + .88f;
        if (second >= 2) second -= 2;
        float echo = incoming ? .5f - second : second - .565f;
        boolean close = distance < 18*18;
        boolean mid = distance < RIM_RANGE;
        boolean edge = mid && separateRim;
        boolean front = b > 0 && a < .5f;
        boolean glint = close && !hot && fleck < .5f && fleck+.038f > 0;
        boolean tail = speed >= 4 && close && echo < .5f && echo+.065f > 0;
        if (!edge && !front && !glint && !tail) return;
        int ink = mid ? tone.trail() : hot || distance > 30*30 ? tone.distant() : tone.echo();
        for (int i = offset; i < offset+count; i++) {
            var face = lips != null && i >= 12 ? lips[i-12] : panes[i];
            if (!face.visible(x,y,z,rim)) continue;
            int base = face.mirrored ? face.undercoat(tone) : 0;
            if (edge) {
                // Dark meniscus against the inside of the glass, not a per-block outline.
                int shade = face.n.y > .3 ? tone.rim() : tone.shadow();
                face.strip(pose,out,light,x,y,z,rim,start,.5f,-.985f*r,-.68f*r,shade,base);
            }
            if (front) {
                float width = r * (mid ? .22f : .30f);
                face.strip(pose,out,light,x,y,z,rim,Math.max(start,a),b,-width,width,ink,0);
                if (hot && mid) {
                    float spark = incoming ? a : b-.052f;
                    face.strip(pose,out,light,x,y,z,rim,Math.max(start,spark),spark+.052f,width,.52f*r,tone.glint(),base);
                }
            }
            if (glint) {
                face.strip(pose,out,light,x,y,z,rim,Math.max(start,fleck),fleck+.038f,.31f*r,.66f*r,tone.glint(),base);
            }
            if (tail) {
                face.strip(pose,out,light,x,y,z,rim,Math.max(start,echo),echo+.065f,-.50f*r,-.27f*r,
                        tone.echo(),base);
            }
        }
    }

    /// All vectors here are static geometry. The hot path writes only primitives.
    private record Pane(Vec3 c, Vec3 dc, Vec3 u, Vec3 du, Vec3 v, Vec3 dv, Vec3 n,
                        float start, float end, boolean reverse, boolean mirrored) {
        int undercoat(WaterInk tone) {
            return n.y > .5 ? tone.roof() : n.y < -.5 ? tone.base() : tone.wall();
        }

        boolean visible(float x, float y, float z, float r) {
            return (x+c.x)*n.x + (y+c.y)*n.y + (z+c.z)*n.z < -r;
        }

        void strip(PoseStack.Pose pose, VertexConsumer out, int light, float x,float y,float z,
                   float r, float a, float b, float left, float right, int colour, int base) {
            float lo = Math.max(start,a);
            float hi = Math.min(end,b);
            if (hi-lo < 1e-6f) return;
            float p = (lo-start)/(end-start), q = (hi-start)/(end-start);
            band(pose,out,light,x,y,z,r,p,q,left,right,colour,base);
        }

        void band(PoseStack.Pose pose, VertexConsumer out, int light, float x,float y,float z,
                  float r, float p, float q, float left, float right, int colour, int base) {
            if (reverse) { float saved = p; p = q; q = saved; }
            int from = base == 0 ? colour : ARGB.srgbLerp(p,base,colour);
            int to = base == 0 ? colour : ARGB.srgbLerp(q,base,colour);
            point(pose,out,light,x,y,z,r,p,left,from);
            point(pose,out,light,x,y,z,r,p,right,from);
            point(pose,out,light,x,y,z,r,q,right,to);
            point(pose,out,light,x,y,z,r,q,left,to);
        }

        private void point(PoseStack.Pose pose, VertexConsumer out, int light, float x,float y,float z,
                           float r, float t, float k, int colour) {
            float a = (float)(x + c.x + dc.x*t + (u.x+du.x*t)*k + (v.x+dv.x*t)*r);
            float b = (float)(y + c.y + dc.y*t + (u.y+du.y*t)*k + (v.y+dv.y*t)*r);
            float d = (float)(z + c.z + dc.z*t + (u.z+du.z*t)*k + (v.z+dv.z*t)*r);
            out.addVertex(pose,a,b,d).setColor(colour).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
        }
    }
}
