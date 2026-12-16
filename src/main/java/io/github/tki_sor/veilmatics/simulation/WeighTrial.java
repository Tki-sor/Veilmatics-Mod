package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.simulation.BranchBeam.Ratio;
import org.jspecify.annotations.Nullable;

/// Two modes, deliberately not blended. A demonstration has a finite
/// upstream tank and a powered relay. The metrology bench reweighs exactly
/// the two marked OUTGOING columns; it can never synthesize a redirect.
public final class WeighTrial {
    public static final int STEP = RelayGear.TICKS;
    public static final int LENGTH = 40;
    public static final int TICKS = LENGTH * STEP;
    public static final int ISOLATE = 4 * Electrical.TICKS_PER_SECOND / STEP;
    public static final int RESUME = 12 * Electrical.TICKS_PER_SECOND / STEP;
    public static final int A = 1, B = 2;

    public record Stroke(int fromA, int fromB, long sumA, long sumB, int source, int closed,
                         boolean next, int comparator, boolean probing, boolean retreat, boolean active) {}

    private final @Nullable FlowChart actual;
    private final Stroke[] film;
    private final Ratio goal;
    private final RelayGear gear;
    private final int cut, a, b;
    private int peak = 1;
    private long high = 1;

    public WeighTrial(Ratio goal, RelayGear gear, int cut, @Nullable FlowChart actual, int a, int b) {
        this.actual = actual;
        this.goal = goal;
        this.gear = gear;
        this.cut = cut;
        this.a = a;
        this.b = b;
        var head = new BranchBeam();
        film = new Stroke[actual == null ? LENGTH : actual.teeth()];
        int stock = ProcessWater.RESERVE_MB;
        for (int i = 0; i < film.length; i++) {
            int left = 0, right = 0, locked = 0;
            if (actual == null) {
                if (i >= ISOLATE && i < RESUME) locked = cut;
                int turn = gear.demandMb(ProcessWater.RESERVE_MB, stock);
                int paid = gear.paidMb(turn, turn * RelayGear.J_PER_MB);
                if (head.second()) {
                    if ((locked & B) == 0) right = paid;
                } else if ((locked & A) == 0) left = paid;
                stock -= left + right;
            } else {
                left = actual.mb(i, a, true);
                right = actual.mb(i, b, true);
            }
            // At half-second steps the pilot's 2 s and 4 s limits are
            // exactly representable. A measured sheet never arms a timer:
            // a blank column cannot say which valve shut or at what tick.
            head.settle((long)i * STEP, goal, actual == null, left, right);
            film[i] = new Stroke(left, right, head.a(), head.b(), stock, locked,
                    head.second(), head.indication(), head.checking(), head.rest(), left != 0 || right != 0);
            peak = Math.max(peak, Math.max(left, right));
            high = Math.max(high, Math.max(head.a(),head.b()));
        }
    }

    public boolean matches(Ratio ratio, RelayGear drive, int gate, @Nullable FlowChart chart, int left, int right) {
        return goal == ratio && gear == drive && cut == gate && chart == actual && a == left && b == right;
    }
    public boolean measured() { return actual != null; }
    public int ticks() { return actual == null ? TICKS : actual.ticks(); }
    public int length() { return film.length; }
    public int at(double phase) { return Math.clamp((int)(phase * ticks())/STEP,0,film.length-1); }
    public int start(int i) { return i * STEP; }
    public int end(int i) { return Math.min((i+1)*STEP,ticks()); }
    public Stroke beat(int index) { return film[index]; }
    public int height(long amount) { return (int)Math.ceilDiv(amount * 24, high); }
    public int pen(int amount) { return (int)Math.ceilDiv((long)amount * 7, peak); }

    public int next(int k) {
        for (int j = 1; j <= film.length; j++) {
            int i = (j+k) % film.length;
            if (i == 0) return i;
            var x = film[i-1];
            var y = film[i];
            if (x.next != y.next || x.closed != y.closed || x.retreat != y.retreat
                    || x.active != y.active || x.fromA != y.fromA || x.fromB != y.fromB) return i;
        }
        return k;
    }

    public static int leading(FlowChart chart, int except) {
        int best = -1;
        long total = -1;
        for (int p=0; p<FlowChart.PORTS; p++) {
            if (p == except) continue;
            long amount = 0;
            for (int i=0; i<chart.teeth(); i++) amount += chart.mb(i,p,true);
            if (amount > total) { total = amount; best = p; }
        }
        return best;
    }
}
