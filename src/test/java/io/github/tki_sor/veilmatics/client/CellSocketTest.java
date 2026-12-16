package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;

/// The sleeve is inset in the host. No shared depth plane with the neighbour's
/// flange and no intrusion into either moving electrode.
public final class CellSocketTest {
    private static void require(boolean valid, String what) {
        if (!valid) throw new AssertionError(what);
    }

    public static void main(String[] args) {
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
        System.out.println("CellSocket: six faces; cached, centred, recessed and inside the existing footprint.");
    }
}
