package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;

/// Model fields share an integer with the last cutting stroke and paid power.
/// Every possible crown arrangement must survive old or partial payments.
public final class CoppiceTest {
    private CoppiceTest() {}

    public static void main(String[] args) {
        // The real menu sends a signed short. Even NW lower corners, upper
        // beds at +8, shadows and empty slots must survive that transport.
        for (int x = -Coppice.REACH; x <= Coppice.REACH; ++x)
            for (int y = -Coppice.REACH; y <= Coppice.REACH; ++y)
                for (int z = -Coppice.REACH; z <= Coppice.REACH; ++z)
                    for (int exposure = 0; exposure < 3; exposure++) {
                        int word = (short) Coppice.crown(x, y, z, exposure != 0, exposure == 2);
                        int shaded = (short) (word | Coppice.HOOD);
                        assert shaded < 0 && Coppice.hood(shaded) && !Coppice.hood(word);
                        assert Coppice.east(shaded) == x && Coppice.south(shaded) == z && Coppice.rise(shaded) == y;
                        assert Coppice.open(shaded) == Coppice.open(word) && Coppice.top(shaded) == Coppice.top(word);
                        assert word > 0 && Coppice.east(word) == x && Coppice.south(word) == z;
                        assert Coppice.rise(word) == y && Coppice.top(word) == (exposure != 0);
                        assert Coppice.open(word) == (exposure == 2);
                    }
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
        for (int n = 1; n <= Coppice.LIMIT; n++) {
            for (int sun = 0; sun <= n; sun++) {
                int hoods = n - sun, daytime = Coppice.profile(n, sun, hoods, false);
                int night = Coppice.profile(n, 0, n, true);
                int stamp = daytime | (n * Coppice.WINDOW_J << Coppice.DRAW) | Coppice.CUT | Coppice.LENS_ACTIVE;
                assert Coppice.recentJ(stamp) == n * Coppice.WINDOW_J;
                assert Coppice.lenses(stamp) == hoods && Coppice.sun(stamp) == sun;
                assert Coppice.lit(stamp) == n && Coppice.beds(stamp) == n && (stamp & Coppice.DARK) == 0;
                assert Coppice.lenses(night) == n && (night & Coppice.DARK) != 0 && Coppice.fault(night) == Coppice.CLEAR;
                int remaining = Coppice.JOULES, paid = 0, moon = 0;
                while (remaining > 0) {
                    int grid = Math.min(remaining, sun * Coppice.WINDOW_J);
                    remaining -= grid;
                    paid += grid;
                    int lunar = Math.min(remaining, hoods * Coppice.WINDOW_J);
                    remaining -= lunar;
                    moon += lunar;
                }
                assert paid + moon == Coppice.JOULES;
                assert (moon == 0) == (hoods == 0) && (paid == 0) == (sun == 0);
            }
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
