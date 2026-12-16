package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.simulation.press.PressRule;

/// One dedicated inlet per material. FeedLimit is the same pocket cut as
/// the build tool, here with the actual shaped transfer tray: N N / PSP.
/// This is a steady ceiling with open storage, belts or two free outlets, not an inventory
/// measurement. A busy upstream press and its power are outside the cell.
public record TrayRun(Source source, boolean fastCopper, boolean paired, Outlet outlet,
                      int plates, int copper, int shafts, int capacity,
                      Limit bottleneck, int trays, int periodTicks) {
    private static final int MINUTE = 60 * Electrical.TICKS_PER_SECOND;
    private static final int IRON = 1 << 3 | 1 << 5, COPPER = 1 | 1 << 2, AXLE = 1 << 4;
    public static final int BATCH = 2;
    private static final int STAGE = AssemblyClock.cycleTicks(true);
    private static final Source[] SOURCES = Source.values();
    private static final Outlet[] OUTLETS = Outlet.values();
    private static final int ROW = OUTLETS.length * 4;
    private static final TrayRun[] CASES = new TrayRun[SOURCES.length * ROW];

    public enum Outlet { STORAGE, BELT, SPLIT }

    public enum Source { PRESS, DRIVE, RACK, DIRECT, TANDEM }
    public enum Limit { PRESS, PICKER, COPPER, SINGLE, PAIR, SLIDE }

    static {
        for (var src : SOURCES) for (int switches = 0; switches < ROW; switches++) {
            CASES[src.ordinal() * ROW + switches] = build(src, (switches & 1) != 0,
                    (switches & 2) != 0, OUTLETS[switches >>> 2]);
        }
    }

    public static TrayRun of(int input, boolean fastCopper, boolean paired) {
        return of(input, fastCopper, paired, false);
    }

    public static TrayRun of(int input, boolean fastCopper, boolean paired, boolean toBelt) {
        return of(input, fastCopper, paired, toBelt ? Outlet.BELT.ordinal() : Outlet.STORAGE.ordinal());
    }

    public static TrayRun of(int input, boolean fastCopper, boolean paired, int outlet) {
        int row = Math.floorMod(input, SOURCES.length);
        int dispatch = Math.floorMod(outlet, OUTLETS.length);
        return CASES[ROW * row + (fastCopper ? 1 : 0) + (paired ? 2 : 0) + dispatch * 4];
    }

    public boolean toBelt() { return outlet == Outlet.BELT; }

    public int nextOutlet() {
        return (outlet.ordinal() + 1) % OUTLETS.length;
    }

    private static TrayRun build(Source source, boolean fastCopper, boolean paired, Outlet outlet) {
        int cold = BeltTransfer.itemsPerMinute(false);
        int hand = MINUTE / AssemblyClock.armTicks(source == Source.TANDEM);
        int iron = switch (source) {
            case PRESS, DRIVE -> Math.min(hand, MINUTE / PressRule.cycleTicks(source == Source.DRIVE));
            case RACK -> hand;
            case DIRECT -> BeltTransfer.itemsPerMinute(true);
            // Both the single and rotary picker draw from the same full
            // crate, not from a 75/min feed belt. There is one pickup per turn.
            case TANDEM -> hand;
        };
        int copper = BeltTransfer.itemsPerMinute(fastCopper);
        int nominal = MINUTE * BATCH / AssemblyClock.cycleTicks(paired);
        var cap = FeedLimit.measure(IRON | COPPER | AXLE, BATCH, nominal * 1_000,
                new FeedLimit.Channel(iron * 1_000, IRON),
                new FeedLimit.Channel(copper * 1_000, COPPER),
                new FeedLimit.Channel(cold * 1_000, AXLE));
        Limit why = switch (cap.pockets()) {
            case IRON -> source == Source.RACK || source == Source.TANDEM ? Limit.PICKER : Limit.PRESS;
            case COPPER -> Limit.COPPER;
            default -> paired ? Limit.PAIR : Limit.SINGLE;
        };
        int rate = cap.ceiling() / 1_000;
        // Two open outlets accept the entire pair. The shoes have to
        // return before the next pair; they do not hold up the empty die.
        int spacing = AssemblyClock.dispatchTicks(paired, BATCH, outlet == Outlet.BELT);
        if (outlet == Outlet.SPLIT) spacing = Math.max(spacing, OutfeedTrial.STROKE);
        int dispatch = MINUTE * BATCH / spacing;
        if (dispatch < rate) {
            rate = dispatch;
            why = Limit.SLIDE;
        }
        return new TrayRun(source, fastCopper, paired, outlet, iron, copper, cold, nominal,
                why, rate, Math.ceilDiv(MINUTE * BATCH, rate));
    }

    public boolean usesArm() { return source != Source.DIRECT; }

    public boolean rotary() { return source == Source.TANDEM; }

    public int joules() {
        return AssemblyClock.BATCH_J + (usesArm() ? 2 * 2 * AssemblyClock.ARM_HALF_J : 0);
    }

    public int connectedW() {
        int actuators = paired ? 2 : 1;
        return (int) (Electrical.watts(AssemblyClock.STEP_J, AssemblyClock.STEP_TICKS) * actuators
                + (usesArm() ? AssemblyClock.armWatts(rotary()) : 0));
    }

    public double meanW() { return Electrical.watts(joules(), periodTicks); }

    /// Tool age on a repeating production line. Clamp t=0..20 and
    /// press t=20..40. At a period below 40, the press working when
    /// t=0 belongs to the PREVIOUS tray. A cold line still takes both steps.
    public Flight flight(double fraction) {
        double tick = fraction >= 1 ? 0 : Math.max(0, fraction) * periodTicks;
        double age = tick - STAGE;
        if (age < 0) age += periodTicks;
        return new Flight(tick / STAGE, age / STAGE);
    }

    public record Flight(double locator, double die) {
        public boolean aligning() { return locator >= 0 && locator < 1; }
        public boolean stamping() { return die >= 0 && die < 1; }
    }
}
