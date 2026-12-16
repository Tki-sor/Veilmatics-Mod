package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;
import static io.github.tki_sor.veilmatics.simulation.RainLayout.*;

import java.util.Random;

public final class RainLayoutTest {
    private static void yes(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void audit(Surface base, Cut cut) {
        var plan = route(base, cut);
        var laid = plan.result();
        int paid = plan.additions();
        yes((laid.fitted() & base.fitted()) == base.fitted(), "old panels kept");
        yes((laid.low() & base.fitted()) == base.low() && (laid.high() & base.fitted()) == base.high(),
                "old spouts kept");
        yes((paid & (~cut.area() | cut.skipped() | base.occupied() | base.fitted())) == 0, "paid over obstacle");
        yes((paid & ~plan.after()) == 0 && plan.gain() >= plan.cost(), "unconnected purchase");
        yes(plan.after() == laid.connected() && (plan.before() & ~plan.after()) == 0, "production disagrees");
        yes(route(laid, cut).cost() == 0, "repeated payment");
        for (int i = 0; i < AREA; i++) if ((plan.isolated() & 1 << i) != 0) {
            for (int n = 0; n < AREA; n++) if ((plan.after() & 1 << n) != 0)
                yes(Math.abs(x(n) - x(i)) + Math.abs(z(n) - z(i)) != 1, "paid less than possible");
        }
    }

    public static void main(String[] args) {
        var empty = new Surface(0, 0, 0, 0);
        var wide = new Cut(0);
        var narrow = wide.tap(CENTER);
        var full = route(empty, wide);
        yes(full.cost() == 24 && full.gain() == 24 && full.after() == FIELD + HUB, "full deck");
        yes(full.result().low() == (CanopyTrial.DEFAULT_LOW & FIELD)
                && full.result().high() == (CanopyTrial.DEFAULT_HIGH & FIELD), "match trial");
        var inner = route(empty, narrow);
        yes(inner.cost() == 8 && route(inner.result(), wide).cost() == 16, "staged construction");
        yes(full.result().direction(index(1,1)) == 3
                && route(empty, wide.axis()).result().direction(index(1,1)) == 0, "main gutter");
        yes(wide.tap(CENTER).tap(CENTER).equals(wide) && !new Cut(HUB).valid()
                && !new Cut(-1).valid() && !new Cut(1 << 30).valid(), "cut flags");
        int a = index(1,0), b = index(2,0);
        var detour = route(empty, wide.tap(a));
        yes(detour.cost() == 23 && (detour.result().direction(b) & 1) == 0, "detour");
        var disjoint = route(empty, wide.tap(index(1,2)).tap(index(2,1)));
        yes(disjoint.cost() == 21 && disjoint.isolated() == 1 << index(2,2), "isolated corner");
        int bridge = 1 << a;
        var existing = full.result();
        var cracked = new Surface(FIELD ^ bridge, existing.low(), existing.high(), 0);
        var repaired = route(cracked, wide);
        yes(repaired.cost() == 1 && repaired.gain() == 2 && repaired.after() == FIELD + HUB, "repair");
        int turn = 1 << a | 1 << b;
        var cycle = new Surface(turn, turn, 1 << b, 0);
        yes(route(cycle, wide).after() == (FIELD ^ turn) + HUB, "foreign loop remains untouched");
        var rng = new Random(58604218);
        for (int n = 0; n < 12000; n++) {
            int occupied = rng.nextInt() & rng.nextInt();
            var surface = new Surface(rng.nextInt() & rng.nextInt(), rng.nextInt(), rng.nextInt(), occupied);
            var cut = new Cut(rng.nextInt() & FIELD & rng.nextInt());
            if (rng.nextBoolean()) cut = cut.tap(CENTER);
            audit(surface, cut);
            audit(surface, cut.axis());
        }
    }
}
