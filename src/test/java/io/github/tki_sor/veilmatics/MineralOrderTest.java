package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.MineralOrder;
import java.util.Random;

/// Brute force over both lots; independent of the bounded linear solver.
public final class MineralOrderTest {
    public static void main(String[] args) {
        var yard = MineralOrder.plan(4, 4, 0, 0, 64, 64);
        if (yard.iron().raw() != 5 || yard.copper().raw() != 5 || yard.iron().carry() != 4
                || yard.copper().carry() != 4 || yard.water() != 2500 || yard.joules() != 24000)
            throw new AssertionError(yard);
        var loaded = MineralOrder.plan(1, 1, 9, 9, 0, 0);
        if (!loaded.feasible() || loaded.water() != 0 || loaded.joules() != 1000)
            throw new AssertionError(loaded);
        var rand = new Random(0x486c827);
        for (int n = 0; n < 32000; n++) {
            int a = rand.nextInt(33), b = rand.nextInt(33), i0 = rand.nextInt(10), c0 = rand.nextInt(10);
            int im = rand.nextInt(65), cm = rand.nextInt(65);
            int total = 129, count = 129, bias = 129;
            for (int i = 0; i <= im; i++) for (int c = 0; c <= cm; c++) {
                int x = (i0 + 6 * i + 2 * c) / 9, y = (c0 + 6 * c + 2 * i) / 9;
                if (x < a || y < b) continue;
                if (i + c < total || i + c == total &&
                        (x + y < count || x + y == count && Math.abs(i - c) < bias)) {
                    total = i + c;
                    count = x + y;
                    bias = Math.abs(i - c);
                }
            }
            var result = MineralOrder.plan(a, b, i0, c0, im, cm);
            int i = result.iron().raw(), c = result.copper().raw();
            if (result.feasible() != (total < 129) || i < 0 || c < 0 || i > im || c > cm
                    || total == 129 && (i != im || c != cm)
                    || total < 129 && (result.washes() != total || result.strokes() != count || Math.abs(i - c) != bias)
                    || 9 * result.iron().bars() + result.iron().carry() != i0 + 6 * i + 2 * c
                    || 9 * result.copper().bars() + result.copper().carry() != c0 + 6 * c + 2 * i)
                throw new AssertionError(result);
        }
    }
}
