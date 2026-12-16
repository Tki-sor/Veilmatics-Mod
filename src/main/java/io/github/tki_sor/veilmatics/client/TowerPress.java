package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SheetMetal.*;

import io.github.tki_sor.veilmatics.simulation.ReserveGlass;

/// Each die stamps one quarter: its face and the following diagonal. The
/// level scale and the moving float share the same calibrated travel.
final class TowerPress {
    private static final float RAD = 5.04f, TAN = .41421356f;
    private static final float SKIRT = 1.875f, CAP = 14.125f;

    private TowerPress() {}

    private static void pane(SheetMetal s, Ink glass, float lo, float hi,
                             float x0, float z0, float x1, float z1) {
        var a = s.at(x0,lo,z0);
        var b = s.at(x0,hi,z0);
        var c = s.at(x1,hi,z1);
        var d = s.at(x1,lo,z1);
        long u = glass.uv(.2f,15.8f), v = glass.uv(.2f,.2f),
             w = glass.uv(15.8f,.2f), t = glass.uv(15.8f,15.8f);
        s.quad(glass,a,b,c,d,u,v,w,t);
        s.quad(glass,d,c,b,a,t,w,v,u);
    }

    private static void band(SheetMetal s, int color, float r, float lo, float hi) {
        float t = r * TAN;
        s.side(color, lo,hi, 8-t,8-r, 8+t,8-r);
        s.side(color, lo,hi, 8+t,8-r, 8+r,8-t);
    }

    /// Two concentric octagons. Reversing the radii forms the underside.
    private static void ledge(SheetMetal s, int color, float a, float b, float from, float to) {
        float x = a*TAN, z = b*TAN;
        s.enamel(color, s.at(8-x,from,8-a), s.at(8-z,to,8-b), s.at(8+z,to,8-b), s.at(8+x,from,8-a));
        s.enamel(color, s.at(8+x,from,8-a), s.at(8+z,to,8-b), s.at(8+b,to,8-z), s.at(8+a,from,8-x));
    }

    private static void dial(SheetMetal s, float x, float z) {
        for (int i = 0; i <= 8; i++) {
            boolean quarter = (i & 1) == 0;
            float height = 16 * ReserveGlass.height(i / 8f);
            float width = quarter ? 1.05f : .6f;
            s.side(quarter ? EDGE : ZINC, height-.086f,height+.086f, x,z, x+width,z);
        }
    }

    /// Steel foot, one pair of copper shoes and a tapered square-to-octagonal
    /// neck. The four original horizontal gland axes still terminate at z=2.
    static void base(SheetMetal s, Ink glass) {
        s.side(BLACK, 0,1, 1,1,15,1);
        s.side(COPPER, 1,1.4375f, 1,1,15,1);
        s.side(STEEL, 1.4375f,SKIRT, 1,1,15,1);
        s.enamel(BLACK, s.at(15,0,1),s.at(8,0,8),s.at(1,0,1),s.at(1,0,1));
        s.enamel(NAVY, s.at(1,SKIRT,1),s.at(8,SKIRT,8),s.at(15,SKIRT,1),s.at(15,SKIRT,1));
        pane(s,glass, SKIRT,CAP, 2,2,14,2);
        s.frame(INK, SKIRT,CAP, 1.15f,1.15f, 3.15f,3.15f);
        s.side(ZINC, SKIRT,CAP, 1.15f,1.125f, 1.62f,1.125f);
        s.side(SLATE, SKIRT,CAP, 1.125f,1.62f, 1.125f,1.15f);
        dial(s,2.15f,1.11f);

        s.side(INK,CAP,14.7f, 1,1,15,1);
        s.side(STEEL,14.7f,15, 1,1,15,1);
        // Leave an open socket over the water, rather than a phantom
        // second foundation under every 8-bucket upper section.
        float p = 5.25f, t = p*TAN;
        var a = s.at(1,15,1);
        var b = s.at(8-t,15.6f,8-p);
        var c = s.at(8+t,15.6f,8-p);
        var d = s.at(15,15,1);
        s.enamel(GREY, a,b,c,d);
        s.enamel(STEEL, d,c,s.at(8+p,15.6f,8-t),s.at(8+p,15.6f,8-t));
        s.enamel(NAVY, d,c,b,a);
        s.enamel(NAVY, s.at(8+p,15.6f,8-t),c,d,d);
        band(s, NAVY,p,15.6f,16);
        ledge(s, STEEL,p,RAD,16,16);
        s.raised(BRONZE,COPPER, 15,15.875f, 1.625f,1.625f, 3.125f,3.125f);
    }

    /// A recessed steel spigot under the attachment and a narrow copper gasket
    /// against the pane. Leave the end at the block seam open to its mating plate.
    static void shoe(SheetMetal s, float half, float lo, float hi, float depth) {
        float a = 8-half, b = 8+half, lip = depth-.56f;
        s.side(NAVY,lo,hi, a,lip,a,0);
        s.side(NAVY,lo,hi, b,0,b,lip);
        s.face(STEEL,hi, a,0,b,lip);
        s.face(INK,lo, a,lip,b,0);
        s.raised(BRONZE,COPPER,lo-.2f,hi+.2f, a-.2f,lip,b+.2f,depth);
        s.face(INK,lo-.2f, a-.2f,depth,b+.2f,lip);
    }

    static void section(SheetMetal s, Ink glass, boolean start, boolean end) {
        float lo = start ? SKIRT : 0, hi = end ? CAP : 16;
        float t = RAD*TAN;
        pane(s,glass, lo,hi, 8-t,8-RAD,8+t,8-RAD);
        pane(s,glass, lo,hi, 8+t,8-RAD,8+RAD,8-t);
        // The wider rail carries a scale. The opposing rail is intentionally
        // narrow so that the diagonal is clear when viewed from above.
        s.frame(NAVY, lo,hi, 5.15f,2.51f,6.08f,3.43f);
        s.side(INK, lo,hi, 5.15f,2.49f,6.08f,2.49f);
        s.frame(SLATE, lo,hi, 9.96f,2.63f,10.55f,3.32f);
        dial(s,5.28f,2.465f);
    }

    static void collar(SheetMetal s) {
        // A single dark strap on the lower course, not two stacked caps.
        band(s, SLATE,5.27f,15.56f,16);
        ledge(s, NAVY,RAD,5.27f,15.56f,15.56f);
        ledge(s, ZINC,5.27f,RAD,16,16);
    }

    static void heel(SheetMetal s) {
        band(s, BLACK,5.85f,.125f,1.25f);
        band(s, BRONZE,5.85f,1.25f,SKIRT);
        ledge(s, INK,0,5.85f,.125f,.125f);
        ledge(s, SLATE,5.85f,0,SKIRT,SKIRT);
    }

    static void crown(SheetMetal s, Ink glass) {
        ledge(s, NAVY,4.5f,6.125f,CAP,CAP);
        band(s, INK,6.125f,CAP,14.95f);
        band(s, COPPER,6.125f,14.95f,15.5f);
        ledge(s, GREY,6.125f,5.55f,15.5f,15.875f);
        ledge(s, ZINC,5.55f,4.5f,15.875f,15.875f);
        float t = 4.5f*TAN;
        s.side(NAVY, CAP,15.875f, 8+t,3.5f,8-t,3.5f);
        s.side(NAVY, CAP,15.875f, 12.5f,8-t,8+t,3.5f);
        s.raised(BRONZE, BRASS, 15.5f,16, 7,2.25f,9,3.125f);
        // Transparent inspection disc under the rain throat.
        var a = s.at(8-t,15.65f,3.5f);
        var b = s.at(8,15.65f,8);
        var c = s.at(12.5f,15.65f,8-t);
        var d = s.at(8+t,15.65f,3.5f);
        s.quad(glass, a,b,c,d, glass.uv(1,1),glass.uv(8,14),glass.uv(15,6),glass.uv(11,1));
    }
}
