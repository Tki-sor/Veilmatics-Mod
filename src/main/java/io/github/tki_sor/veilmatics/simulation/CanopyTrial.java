package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;

/// A read-only 24-second shower at one tower. Edit an individual spout,
/// block the sky (not the drain), change the depth or clamp the whole lid.
/// Sample separate one-second receipts, including the last partial catch.
public final class CanopyTrial {
    public static final int SECONDS = 24;
    public static final int TICKS = SECONDS * PERIOD;
    public static final int DEFAULT_WATER = TowerHead.BASE_MB - ProcessWater.BUCKET_MB;
    public static final int ALL = (1 << AREA) - 1;
    public static final int DEFAULT_LOW;
    public static final int DEFAULT_HIGH;
    static {
        int low = 0, high = 0;
        for (int i = 0; i < AREA; i++) {
            int side = x(i) < 0 ? 1 : x(i) > 0 ? 3 : z(i) < 0 ? 2 : 0;
            low |= (side & 1) << i;
            high |= (side >> 1) << i;
        }
        DEFAULT_LOW = low;
        DEFAULT_HIGH = high;
    }

    /// Two direction bit planes (N/E/S/W), an independent occlusion mask and
    /// the tower seed. The central cell has no outlet; its low bit latches shut.
    public record Settings(int low, int high, int covers, int tower, boolean storm) {
        public static int seed(int courses, int water) {
            int height = Math.clamp(courses, 0, TowerHead.COURSES);
            return height << 16 | Math.clamp(water, 0, TowerHead.capacity(height));
        }
        public int direction(int i) { return (low >>> i & 1) | ((high >>> i & 1) << 1); }
        public boolean latched() { return (low & HUB) != 0; }
        public boolean shaded(int i) { return (covers & 1 << i) != 0; }
        public int courses() { return tower >>> 16; }
        public int initial() { return tower & 65535; }
        public int capacity() { return TowerHead.capacity(courses()); }
        public Settings turn(int i) {
            int bit = 1 << i;
            return new Settings(low ^ bit, i == CENTER ? high : high ^ (low & bit), covers, tower, storm);
        }
        public Settings shade(int i) {
            return new Settings(low, high, covers ^ 1 << i, tower, storm);
        }
    }

    public record Frame(int second, int volume, Run catchment) {}

    private final Settings plan;
    private final int connected;
    private final int exposed;
    private final int potential;
    private final int[] paths = new int[AREA];
    private final int faults;
    private final Frame[] frames = new Frame[SECONDS + 1];

    public CanopyTrial(Settings plan) {
        this.plan = plan;
        var roof = new RainDeck();
        for (int i = 0; i < AREA; i++) {
            int d = plan.direction(i);
            roof.aim(i, d == 1 ? 1 : d == 3 ? -1 : 0, d == 2 ? 1 : d == 0 ? -1 : 0);
        }
        connected = roof.connected();
        int stops = 0;
        for (int start = 0; start < AREA; start++) {
            int cursor = start, mask = 0;
            while (true) {
                mask |= 1 << cursor;
                if (cursor == CENTER) break;
                int to = roof.downstream(cursor);
                if (to < 0) {
                    stops |= 1 << cursor;
                    break;
                }
                if ((mask & 1 << to) != 0) {
                    // Every vertex on a cycle is the repeated vertex of
                    // at least one walk; upstream feeders are not at fault.
                    stops |= 1 << to;
                    break;
                }
                cursor = to;
            }
            paths[start] = mask;
        }
        faults = stops;
        exposed = Integer.bitCount(connected & ~plan.covers);
        potential = plan.latched() ? 0 : exposed * RainDeck.drops(plan.storm);
        int fill = plan.initial();
        for (int second = 0; second <= SECONDS; second++) {
            int accepted = second == 0 ? 0 : Math.min(potential, plan.capacity() - fill);
            var run = roof.runoff(~plan.covers, plan.storm, accepted);
            fill += run.amount();
            frames[second] = new Frame(second, fill, run);
        }
    }
    public Settings plan() { return plan; }
    public boolean connected(int i) { return (connected & 1 << i) != 0; }
    public boolean fault(int i) { return (faults & 1 << i) != 0; }
    public int path(int i) { return paths[i]; }
    public int attached() { return Integer.bitCount(connected); }
    public int exposed() { return exposed; }
    public int potential() { return potential; }
    public Frame at(double phase) { return frames[Math.clamp((int) Math.floor(phase * SECONDS + 1e-6), 0, SECONDS)]; }
}
