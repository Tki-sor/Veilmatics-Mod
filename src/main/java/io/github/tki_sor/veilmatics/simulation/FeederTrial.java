package io.github.tki_sor.veilmatics.simulation;

/// Four seconds on two separate buses, with the lower demand submitted
/// first. Real machines can bid more often. This experiment isolates one
/// variable at a time: distance, winding clearance, and cross-feed.
public final class FeederTrial {
    public static final int SECONDS = 4;
    public static final int TICKS = SECONDS * Electrical.TICKS_PER_SECOND;
    public static final int STEPS = TICKS / PowerWindow.TICKS;
    public static final int UNITS = 4;
    public static final int UNIT_J = PowerWindow.LINE_J / UNITS;
    public static final int UNIT_W = Electrical.CABLE_W / UNITS;

    private FeederTrial() {}

    /// Available supply or requested load, in four equal notches per terminal.
    /// Zero is a disabled terminal, not a disabled cable.
    public record Plan(int length, boolean pair, boolean blocked, boolean assist,
                       int low, int high, int mill, int pump) {
        public Plan {
            if (length < SpanLoss.MIN || length > SpanLoss.BOOST_MAX
                    || low < 0 || low > UNITS || high < 0 || high > UNITS
                    || mill < 0 || mill > UNITS || pump < 0 || pump > UNITS)
                throw new IllegalArgumentException("span settings");
        }

        public boolean boosted() { return pair && !blocked; }
        public boolean connected() { return boosted() || length <= SpanLoss.MAX; }
        public boolean tied() { return boosted() && assist; }
    }

    public record Results(Plan plan, int baseJ, int topJ, int firstJ, int secondJ, int sharedJ) {
        public int paid() { return baseJ + topJ; }
        public int received() { return firstJ + secondJ; }
        public int loss() { return paid() - received(); }
        public int shortfall() {
            return (plan.mill + (plan.pair ? plan.pump : 0)) * UNIT_J * STEPS - received();
        }
    }

    private static final class Feed {
        private final Plan plan;
        private int debt;
        private int available;
        private int paid;

        Feed(Plan plan) { this.plan = plan; }

        int send(int wanted) {
            int bid = SpanLoss.request(wanted, plan.length, debt, plan.boosted());
            int take = Math.min(available, bid);
            if (take <= 0) return 0;
            int out = SpanLoss.output(take, plan.length, debt, plan.boosted());
            debt = SpanLoss.remainder(take, plan.length, debt, plan.boosted());
            available -= take;
            paid += take;
            return out;
        }
    }

    public static Results run(Plan plan) {
        if (!plan.connected()) return new Results(plan, 0, 0, 0, 0, 0);
        Feed a = new Feed(plan), b = new Feed(plan);
        int first = 0, second = 0, shared = 0;
        for (int i = 0; i < STEPS; ++i) {
            a.available = plan.low * UNIT_J;
            b.available = plan.boosted() ? plan.high * UNIT_J : 0;
            int own = a.send(plan.mill * UNIT_J);
            int help = plan.tied() ? b.send(plan.mill * UNIT_J - own) : 0;
            first += own + help;
            shared += help;
            if (!plan.boosted()) continue;
            own = b.send(plan.pump * UNIT_J);
            help = plan.tied() ? a.send(plan.pump * UNIT_J - own) : 0;
            second += own + help;
            shared += help;
        }
        return new Results(plan, a.paid, b.paid, first, second, shared);
    }
}
