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
            int pins = 0;
            for (var p : CellShutter.trip(outlets)) {
                require(p.x() >= 6 && p.x()+p.w() <= 10 && p.z() > 12.73f && p.z()+p.d() < 14,
                        "trip confined to the rear rectifier");
                if (p.face()==CellShutter.Face.IVORY) {
                    require(p.y()+p.h() > 15.7f && p.y()+p.h() < 16, "trip above a full-height lane");
                    pins++;
                }
            }
            require(pins==side+1, "obstruction reads from opposite side");
            for (var p : parts) {
                float right = p.x()+p.w(), back = p.z()+p.d(), top = p.y()+p.h();
                require(p.x() > 0 && p.z() > 0 && p.y() > 10 && right < 16 && back < 16 && top < 16,
                        "gate stays above belt in old block");
                require(p.w() > 0 && p.h() > 0 && p.d() > 0, "positive gate extent");
                if (p.face() == CellShutter.Face.IVORY) {
                    stripes++;
                    require(top > 15.7f, "strip near the roof of the neighbouring store");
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

    private static boolean intersects(SeatCasting.Piece p, float x, float y, float z,
                                      float w, float h, float d) {
        return overlap(p.x(),p.w(),x,w) && overlap(p.y(),p.h(),y,h) && overlap(p.z(),p.d(),z,d);
    }

    private static void seats() {
        int views = 0;
        for (var mill : SeatCasting.Mill.values()) for (var port : Port.values()) {
            var pieces = SeatCasting.pieces(mill, port);
            boolean flush = port == Port.DOWN || mill == SeatCasting.Mill.ANALYZER
                    || mill == SeatCasting.Mill.SOLAR && port.x == 0
                    || mill == SeatCasting.Mill.THROTTLE && port == Port.REAR
                    || mill == SeatCasting.Mill.DRUM && port == Port.UP;
            require(pieces.isEmpty() == flush, "inset contact: " + mill + "/" + port);
            var terminal = SeatCasting.terminal(mill, port);
            if (mill == SeatCasting.Mill.ANALYZER)
                require(terminal.isEmpty() == (port == Port.UP || port == Port.DOWN), "analyzer cheek " + port);
            for (var casting : java.util.List.of(pieces, terminal)) for (var p : casting) {
                // Rotated AABBs remain in the host and return exactly to their original pose.
                var q = p;
                for (int i=0; i<4; ++i) {
                    require(q.x() > 0 && q.y() > 0 && q.z() > 0 &&
                            q.x()+q.w() < 16 && q.y()+q.h() < 16 && q.z()+q.d() < 16,
                            "receiver crosses into a neighbour: " + mill + "/" + port);
                    require(q.w()>0 && q.h()>0 && q.d()>0, "positive seat volume");
                    q = q.turn();
                }
                require(Math.abs(p.x()-q.x()) < .001f && Math.abs(p.z()-q.z()) < .001f &&
                        p.w()==q.w() && p.d()==q.d(), "rotation drift");
                if (mill == SeatCasting.Mill.BOILER) {
                    for (var z : new float[]{ 2.44f, 12.72f })
                        require(!intersects(p,.62f,3.62f,z,6.76f,6.76f,.84f), "blocked flywheel " + port);
                    require(!intersects(p,4.28f,11.65f,8.88f,7.44f,4.35f,1.4f), "blocked crossover " + port);
                    require(!intersects(p,10.98f,5.87f,1.77f,1.98f,5.42f,1.25f), "hidden boiler gauge");
                }
                if (mill == SeatCasting.Mill.DRUM) {
                    require(!intersects(p,3.12f,4.68f,3.12f,9.76f,9.18f,9.76f), "blocked bell");
                    require(!intersects(p,6.76f,4.68f,1.83f,2.48f,9.1f,1.33f), "blocked pressure pointer");
                    for (var x : new float[]{4.46f, 10.06f})
                        require(!intersects(p,x,4.36f,.7f,1.48f,1.82f,1.46f), "blocked drum valve");
                }
                if (mill == SeatCasting.Mill.THROTTLE)
                    require(!intersects(p,3.33f,3.33f,5.17f,9.34f,9.34f,5.78f), "blocked turbine");
                if (mill == SeatCasting.Mill.PUMP) {
                    // Tight bound for every angle of the slotted yoke and the
                    // widest (distant) crank rim. Both rotate with the block.
                    if (p.z() < 9.79f && p.z()+p.d() > 5.99f) {
                        float x = Math.clamp(PumpJack.X, p.x(), p.x()+p.w());
                        float y = Math.clamp(PumpJack.Y, p.y(), p.y()+p.h());
                        require(Math.hypot(x-PumpJack.X, y-PumpJack.Y) > Math.hypot(PumpJack.RAD,1.86f),
                                "fitting stops the rim " + port);
                    }
                    require(!intersects(p,2.47f,7.26f,4.2f,10.29f,5.72f,1.27f), "trapped yoke " + port);
                    require(!intersects(p,10.67f,3.87f,6.59f,2.87f,9.95f,2.82f), "blocked ram " + port);
                }
                if (mill == SeatCasting.Mill.RETORT) {
                    require(!intersects(p,5.59f,6.66f,3.46f,4.82f,6.81f,10.08f), "drilled sight glass " + port);
                    require(!intersects(p,5.24f,3.66f,.58f,5.52f,.87f,3.58f), "blocked retort discharge");
                }
                if (mill == SeatCasting.Mill.PLATING) {
                    require(!intersects(p,2.59f,7.57f,7.91f,10.82f,6.15f,1.86f), "blocks dipping yoke");
                    require(!intersects(p,1.55f,7.90f,3.72f,1.54f,.22f,2.12f), "hides bath pilot");
                    require(!intersects(p,7.52f,15.04f,11.14f,.96f,.34f,.96f), "hides top outlet");
                }
                if (mill == SeatCasting.Mill.REFLUX) {
                    require(!intersects(p,4.02f,12.52f,4.02f,7.96f,1.47f,7.96f), "blocks return rotor " + port);
                    for (var x : new float[]{1.75f, 13.25f})
                        require(!intersects(p,x,4.8f,.7f,1.0f,4.7f,.32f), "hides runoff gauge " + port);
                }
                if (mill == SeatCasting.Mill.RIFFLE) {
                    require(!intersects(p,2.63f,4.2f,2.48f,10.74f,6.2f,9.25f), "hits wash tray");
                    require(!intersects(p,7.36f,6.65f,.54f,1.28f,.82f,1.77f), "covers riffle pilot");
                    for (var x : new float[]{ 4.41f, 8.65f })
                        require(!intersects(p,x,12.48f,11.87f,2.94f,.57f,3.68f), "jammed wash gate");
                }
                if (mill == SeatCasting.Mill.SOLAR) {
                    require(!intersects(p,.04f,4.58f,6.8f,.1f,4.97f,2.4f), "covers solar gauge");
                    require(!intersects(p,15.36f,5.28f,5.78f,.60f,4.44f,4.44f), "hits solar rotor");
                }
                if (mill == SeatCasting.Mill.FURNACE) {
                    require(!intersects(p,4.2f,9.16f,0,7.6f,1.30f,16), "stops billet " + port);
                    require(!intersects(p,3.7f,9.13f,.51f,8.6f,2.84f,.77f), "covers gate " + port);
                    for (var z : new float[]{ 6.8f, 10.66f })
                        require(!intersects(p,5.23f,10.65f,z,5.54f,4.91f,1.69f), "hits coil " + port);
                }
            }
            views += 4;
        }
        require(views == SeatCasting.Mill.values().length * 6 * 4,
                "every machine, six ports, four orientations");
        for (int t=-250; t<1001; ++t) {
            var at = PumpJack.Crank.at(t/1000f);
            require(Math.abs(Math.hypot(at.x()-PumpJack.X, at.y()-PumpJack.Y)-PumpJack.THROW) < .001,
                    "changing throw " + t);
            require(at.x()-.48 > 3 && at.x()+.48 < 7.44, "pin binds in slot " + t);
            require(at.shoe()-.32 > 3.83 && at.shoe()+.32 < 7.99, "piston crosses seal " + t);
        }
        var inside = new SeatCasting.Piece(2,2,2,4,4,4,SeatCasting.Finish.IRON,false);
        var around = new SeatCasting.Piece(1,1,1,6,6,6,SeatCasting.Finish.BLACK,false);
        var shells = java.util.List.of(inside, around);
        for (int plane=0; plane<6; plane++) {
            require(inside.covered(plane, shells), "discard buried plane " + plane);
            require(!around.covered(plane, shells), "keep visible plane " + plane);
        }
    }

    public static void main(String[] args) {
        seats();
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
        System.out.println("CellSocket: " + (SeatCasting.Mill.values().length * 24)
                + " mill orientations; six faces; cached, centred, recessed and inside the existing footprint; 72 gate settings; eight calibrated inlet doses.");
    }
}
