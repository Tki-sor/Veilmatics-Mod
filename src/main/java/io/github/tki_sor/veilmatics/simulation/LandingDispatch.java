package io.github.tki_sor.veilmatics.simulation;

/// A carriage gets a single dispatch decision before it borrows torque. The four
/// bit positions correspond to horizontal faces in circular order, not compass priority.
public final class LandingDispatch {
    public static final int RISE = -1;
    public static final int WAIT = -2;

    private LandingDispatch() {}

    /// A selected floor must keep its order even if the port is occupied.
    /// Redstone intentionally takes a gate out of both sets. A busy neighbour
    /// must never turn a matching plate into a through shipment by accident.
    public static int route(int matching, int general, int available, int next) {
        int preferred = (matching & 15) == 0 ? general & 15 : matching & 15;
        if (preferred == 0) return RISE;
        int candidates = preferred & available;
        if (candidates == 0) return WAIT;
        for (int i = 0; i < 4; i++) {
            int index = (next + i) & 3;
            if ((candidates & (1 << index)) != 0) return index;
        }
        throw new AssertionError("nonempty gate mask");
    }
}
