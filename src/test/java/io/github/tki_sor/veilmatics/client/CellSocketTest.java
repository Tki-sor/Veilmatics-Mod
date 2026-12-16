package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;

/// The sleeve is inset in the host. No shared depth plane with the neighbour's
/// flange and no intrusion into either moving electrode.
public final class CellSocketTest {
    private static void require(boolean valid, String what) {
        if (!valid) throw new AssertionError(what);
    }

    private static boolean overlap(float a, float width, float b, float size) {
        return a + width > b + .0001f && b + size > a + .0001f;
    }

    private static void shutters() {
        for (var main : Port.values()) for (var residue : Port.values()) for (int side = 0; side < 2; side++) {
            int outlets = main.pack(residue, side != 0);
            var expected = side == 0 ? main : residue;
            var parts = CellShutter.parts(outlets);
            require(parts == CellShutter.parts(expected.pack(expected, side != 0)), "cached stop at " + expected);
            int stripes = 0;
            for (var p : parts) {
                float right = p.x()+p.w(), back = p.z()+p.d(), top = p.y()+p.h();
                require(p.x() > 0 && p.z() > 0 && p.y() > 10 && right < 16 && back < 16 && top < 16,
                        "gate stays above belt in old block");
                require(p.w() > 0 && p.h() > 0 && p.d() > 0, "positive gate extent");
                if (p.face() == CellShutter.Face.IVORY) {
                    stripes++;
                    require(top > 13, "strip visible above an adjacent line");
                    require(switch (expected) {
                        case FRONT, DOWN -> back < 2;
                        case REAR, UP -> p.z() > 14;
                        case LEFT -> right < 2;
                        case RIGHT -> p.x() > 14;
                    }, "shutter at " + expected);
                }
                for (var inlet : Port.values()) for (var q : CellSocket.pieces(inlet)) {
                    require(!(overlap(p.x(), p.w(), q.x(), q.w()) && overlap(p.y(), p.h(), q.y(), q.h())
                            && overlap(p.z(), p.d(), q.z(), q.d())), "stop intersects feed " + expected + "/" + inlet);
                }
            }
            require(stripes == side + 1, "distinguish product and return even on the same side");
        }
    }

    private static void jets() {
        float lastRadius = 0;
        for (int band = 0; band < 8; band++) {
            var jet = CellJet.dose(band);
            require(jet.radius() > lastRadius, "actual delivery grades increase the bore");
            lastRadius = jet.radius();
            require((jet.drops() > 0) == (band < 3), "small doses are discrete");
            for (var face : Port.values()) {
                var spout = CellSocket.spout(face);
                require(spout.x()-lastRadius > 1.55f && spout.x()+lastRadius < 14.45f
                        && spout.z()-lastRadius > 1.45f && spout.z()+lastRadius < 10.62f, "inside bath");
                require(jet.ripple() <= 1, "splash within glass");
            }
            for (int i = 0; i <= 120; i++) {
                float t = i / 120f;
                float head = jet.leading(t, 0);
                require(head >= jet.trailing(t), "the tail cannot overtake the leading front");
                if (head < 1) require(jet.impact(t,false) == 0, "do not splash in mid-air");
            }
            require(jet.impact(.1f,true) > 0, "submerged spout needs no fall");
            require(jet.impact(1,false) == 1 && jet.trailing(1) == 1, "impact finishes in twelve ticks");
        }
    }

    public static void main(String[] args) {
        jets();
        shutters();
        for (var face : Port.values()) {
            var pieces = CellSocket.pieces(face);
            require(pieces == CellSocket.pieces(face), "cached " + face);
            var spout = CellSocket.spout(face);
            require(spout.x() - spout.radiusX() > 1.55f && spout.x() + spout.radiusX() < 14.45f
                    && spout.z() - spout.radiusZ() > 1.45f && spout.z() + spout.radiusZ() < 10.62f,
                    "glint inside glazing " + face);
            if (face.x != 0) {
                require(Math.abs(spout.x() - 8) - .3f > 5.42f, "clear of rakes");
            }
            if (face == Port.DOWN) {
                require(pieces.isEmpty(), "plinth is flush");
                continue;
            }
            float closest = 16;
            boolean centred = false;
            for (var p : pieces) {
                float right = p.x() + p.w(), top = p.y() + p.h(), back = p.z() + p.d();
                require(0 < p.w() && 0 < p.h() && 0 < p.d(), "positive extent " + face);
                require(p.x() > 0 && p.y() > 0 && p.z() > 0
                        && right < 16 && top < 16 && back < 16, "one block " + face);
                if (face == Port.UP) {
                    require(p.x() > 6.05f && right < 9.95f, "clear of both electrodes");
                }
                if (p.detail()) continue;
                float clearance = switch (face) {
                    case FRONT -> p.z();
                    case REAR -> 16 - back;
                    case LEFT -> p.x();
                    case RIGHT -> 16 - right;
                    case UP -> 16 - top;
                    case DOWN -> throw new AssertionError();
                };
                closest = Math.min(closest, clearance);
                boolean crossX = p.x() <= 8 && right >= 8;
                boolean crossZ = p.z() <= 8 && back >= 8;
                boolean crossY = p.y() <= 8 && top >= 8;
                if (clearance < .05f) centred |= (face.x != 0 || crossX)
                        && (face.y != 0 || crossY) && (face.z != 0 || crossZ);
            }
            require(Math.abs(closest - .04f) < .001f && centred, "flange centre / offset " + face);
        }
        System.out.println("CellSocket: six faces; cached, centred, recessed and inside the existing footprint; 72 gate settings; eight calibrated inlet doses.");
    }
}
