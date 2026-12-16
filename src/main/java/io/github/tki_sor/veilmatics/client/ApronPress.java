package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SheetMetal.*;

import io.github.tki_sor.veilmatics.server.RainCrownBlock.Phase;
import io.github.tki_sor.veilmatics.simulation.RainSeam.Cut;

/// Press tools face north. Four quarter-turns give the four sides of a pan.
/// The edge opening is shared; the socket may flare into a wider trunk.
final class ApronPress {
    static final float TOP = 5.5f, BED = 4.125f, WET = 4.875f, TOE = 1.375f;
    private static final float SHOULDER = 5.03125f;

    private ApronPress() {}

    // Ease from the flat field into each open gully. Width is a function
    // of the opening only: either pan produces the same rolled edge, even
    // when it is a different depth of branch or turned through 90 degrees.
    private static float turnDown(float radius) {
        return .5f + radius * .1875f;
    }

    /// Face towards the eastern sky. Use a single shade along either
    /// bank of a through channel, irrespective of local discharge axis.
    private static int shade(int turn) {
        return switch (turn & 3) {
            case 0 -> ZINC;
            case 1 -> GREY;
            case 2 -> STEEL;
            default -> SLATE;
        };
    }

    static void sector(SheetMetal s, Ink water, int turn, float hub, float neck, Cut cut) {
        float z = 8 - hub, a = 8 - neck, b = 8 + neck, c = 8 + hub;
        float f = turnDown(hub), g = turnDown(neck);
        var ll = s.at(z-f,TOP,z-f);
        var rr = s.at(c+f,TOP,z-f);
        var left = s.at(z,SHOULDER,z);
        var right = s.at(c,SHOULDER,z);
        var nw = s.at(0,TOP,0);
        var ne = s.at(16,TOP,0);
        if (cut == Cut.SHEET) {
            s.fold(nw, ll, rr, ne);
            s.enamel(shade(turn + 2), ll, left, right, rr);
            s.side(SLATE, BED,SHOULDER, c,z, z,z);
            return;
        }

        // The two bevels meet the next sector at the exact same mitre.
        var lo = s.at(a-g,TOP,0);
        var hi = s.at(b+g,TOP,0);
        s.fold(nw, ll, lo, lo);
        s.fold(hi, rr, ne, ne);
        s.enamel(shade(turn + 1), lo, ll, left, s.at(a,SHOULDER,0));
        s.enamel(shade(turn + 3), s.at(b,SHOULDER,0), right, rr, hi);
        s.side(NAVY, BED,SHOULDER, a,0, z,z);
        s.side(SLATE, BED,SHOULDER, c,z, b,0);
        s.enamel(INK, s.at(a,BED,0), s.at(z,BED,z), s.at(c,BED,z), s.at(b,BED,0));

        if (cut.wet()) {
            stream(s, water, a,b, z,c, 0,z, cut == Cut.POURING);
        } else if (cut == Cut.STOP) {
            // An exposed lip or two outlets facing each other. The short
            // amber end plate is a fault, not an invitation to follow a line.
            s.raised(BRONZE, COPPER, BED,TOP + .125f, a-.375f,1.5f, b+.375f,2.25f);
        } else if (cut.outgoing()) {
            // Recessed discharge sill, visible while aiming a dry sheet.
            s.face(STEEL, BED+.04f, a,.875f, b,1.5f);
        }
    }

    /// The bright front of rain_current moves to lower V. Both halves of
    /// a joint use V=0 mod 8 at the boundary, including a 90-degree turn.
    static void stream(SheetMetal s, Ink water, float a, float b, float c, float d,
                       float lo, float hi, boolean forward) {
        float start = forward ? lo : 16 - lo, end = forward ? hi : 16 - hi;
        s.quad(water, s.at(a,WET,lo), s.at(c,WET,hi), s.at(d,WET,hi), s.at(b,WET,lo),
                water.uv(6.15f,start), water.uv(6.15f,end), water.uv(9.85f,end), water.uv(9.85f,start));
    }

    static void rim(SheetMetal s, boolean left, boolean right) {
        float a = left ? TOE : 0, b = right ? 16 - TOE : 16;
        s.side(BLACK, 3,4, 0,0, 16,0);
        s.side(SLATE, 4,6.75f, 0,0, 16,0);
        s.side(NAVY, BED,6.75f, b,TOE, a,TOE);
        s.enamel(GREY, s.at(0,6.75f,0), s.at(a,6.75f,TOE), s.at(b,6.75f,TOE), s.at(16,6.75f,0));
        // Turn the upstand back on itself. Where two upstands meet, the
        // standing seams miter instead of crossing or laying coplanar caps.
        s.enamel(EDGE, s.at(0,6.78f,0), s.at(left?.35f:0,6.78f,.35f),
                s.at(right?15.65f:16,6.78f,.35f), s.at(16,6.78f,0));
    }

    static void shoe(SheetMetal s, boolean outer) {
        if (outer) {
            s.raised(BRONZE, COPPER, 6.755f,7.375f, 0,0, 2.625f,2.625f);
            s.side(OXIDE, TOP,6.76f, 2.625f,1.375f, 2.625f,2.625f);
            s.side(OXIDE, TOP,6.76f, 2.625f,2.625f, 1.375f,2.625f);
            s.face(BRASS, 7.407f, .375f,.375f, 1.375f,1.375f);
        } else {
            // No floor diagonally opposite: finish the inside corner where
            // the other two pans end. No doubled posts on through joints.
            s.raised(BRONZE, COPPER, TOP,6.75f, 0,0, TOE,TOE);
        }
    }

    static void base(SheetMetal s, boolean crown) {
        s.face(INK, 3, 16,0, 0,16);
        if (crown) {
            s.frame(SLATE, 1,3, 4,4, 12,12);
            s.frame(OXIDE, 0,1, 4,4, 12,12);
            s.face(INK, 0, 12,4, 4,12);
        }
    }

    /// Four short arches leave the actual passages open beneath the strainer.
    static void arch(SheetMetal s) {
        s.raised(BRONZE, COPPER, BED,7, 3,3, 5.15f,5.15f);
        s.raised(OXIDE, COPPER, 6,6.8125f, 5.15f,3.25f, 10.85f,4.5f);
        s.face(OXIDE, 6, 10.85f,3.25f, 5.15f,4.5f);
        s.face(BRASS, 7.03f, 3.25f,3.25f, 4.35f,4.35f);
        s.face(BRASS, 6.84f, 5.15f,3.25f, 10.85f,3.55f);
    }

    static void crown(SheetMetal s, Phase phase, int flow) {
        boolean shut = phase == Phase.PAUSE || phase == Phase.SHUT;
        s.face(BLACK, BED, 4.375f,4.375f, 11.625f,11.625f);
        if (shut || phase == Phase.FROST || phase == Phase.FULL) {
            boolean frost = phase == Phase.FROST;
            int plate = frost ? FROST : shut ? STEEL : BRONZE;
            s.raised(INK,plate, 5.125f,6.5f, 4.875f,4.875f, 11.125f,11.125f);
            int key = frost ? WHITE : shut ? COPPER : BRASS;
            s.raised(INK,key, 6.5f,7.25f, 5.375f,7.25f, 10.625f,8.75f);
            if (phase == Phase.SHUT)
                s.raised(BRONZE,BRASS, 6.5f,7.625f, 7.375f,5.5f, 8.625f,10.5f);
            return;
        }
        if (phase == Phase.RAIN) {
            s.face(DEEP,WET-.05f, 4.375f,4.375f, 11.625f,11.625f);
            s.face(BLACK,WET, 6.5f,6.5f, 9.5f,9.5f);
            float lip = 6f + (15 - flow) * (3f / 32);
            slat(s,5.25f,lip);
            slat(s,16-lip,10.75f);
        } else {
            slat(s,5.75f,6.5f);
            slat(s,9.5f,10.25f);
        }
        slat(s,7.625f,8.375f);
    }

    private static void slat(SheetMetal s, float left, float right) {
        s.raised(INK,GREY, 5.125f,5.75f, left,4.25f, right,11.75f);
        s.face(NAVY,5.125f, right,4.25f, left,11.75f);
    }
}
