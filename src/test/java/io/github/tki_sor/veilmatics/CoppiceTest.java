package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;

/// Model fields share an integer with the last cutting stroke and paid power.
/// Every possible crown arrangement must survive old or partial payments.
public final class CoppiceTest {
    private CoppiceTest() {}

    public static void main(String[] args) {
        assert Coppice.cycle(0) == 0 && Coppice.watts(0) == 0;
        for (int beds = 0; beds <= Coppice.LIMIT; ++beds) {
            for (int lit = 0; lit <= beds; ++lit) {
                for (int f = Coppice.CLEAR; f <= Coppice.ROOF; ++f) {
                    int value = Coppice.pack(beds, lit, f) | Coppice.CUT | (lit * Coppice.WINDOW_J << Coppice.DRAW);
                    assert Coppice.beds(value) == beds && Coppice.lit(value) == lit && Coppice.fault(value) == f;
                    assert (value & Coppice.CUT) != 0 && (value >>> Coppice.DRAW) == lit * Coppice.WINDOW_J;
                }
            }
        }
        for (int lit = 1; lit <= Coppice.LIMIT; ++lit) {
            int left = Coppice.JOULES;
            int ticks = 0, energy = 0;
            while (left > 0) {
                int payment = Math.min(left, Coppice.watts(lit) * PowerWindow.TICKS / 20);
                assert payment > 0 && payment <= lit * Coppice.WINDOW_J;
                energy += payment;
                left -= payment;
                ticks += PowerWindow.TICKS;
            }
            assert ticks == Coppice.cycle(lit) && energy == 2400;
        }
        assert Coppice.cycle(16) == 60 && Coppice.watts(16) == 800;
        assert Coppice.WATER_MB * 20 == 5000;
        try {
            Coppice.pack(15, 16, Coppice.CLEAR);
            throw new AssertionError("more exposed crowns than beds");
        } catch (IllegalArgumentException expected) {
            // No invalid geometry on the client.
        }
    }
}
