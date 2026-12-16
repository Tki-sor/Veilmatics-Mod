package io.github.tki_sor.veilmatics.simulation;

/// One glass on a fully loaded turbine. Three reproducible climate intervals,
/// not a forecast: a clear noon, a short shower, then darkness. Every second
/// uses the same integer heat/water decisions as SunwellBlock. Scrubbing can
/// run backward without retaining a snapshot for every individual grain.
public final class AfterglowTrial {
    public static final int BRIGHT = ThermalSand.CAPACITY / ThermalSand.CHARGE / ThermalSand.RECEIVE;
    public static final int SHOWER = 25;
    public static final int NIGHT = BRIGHT + SHOWER;
    public static final int END = NIGHT + ThermalSand.CAPACITY / ThermalSand.COST / ThermalSand.RELEASE;
    public static final int PLAY_TICKS = Electrical.TICKS_PER_SECOND * 22;

    private AfterglowTrial() {}

    public record Sample(int seconds, int grains, int change, int direct, int intake) {
        public int millibuckets() { return direct - Math.min(0, change); }
        public int power() { return millibuckets() * SolarArc.J_PER_MB; }
        public int heatJ() { return ThermalSand.energyJ(grains); }
        public int usableSeconds() { return grains / ThermalSand.COST / ThermalSand.RELEASE; }
        public int spill() { return Math.max(0, intake - direct - Math.max(0, change)); }
    }

    public static Sample at(int mirrors, boolean refill, boolean assist, boolean locked, int seconds) {
        int count = Math.clamp(mirrors, 0, SolarArc.sites(SolarArc.HEIGHT));
        int t = Math.clamp(seconds, 0, END), grains = 0;
        for (int phase = 0; phase <= 2; ++phase) {
            int from = phase == 0 ? 0 : phase == 1 ? BRIGHT : NIGHT;
            int to = phase == 0 ? BRIGHT : phase == 1 ? NIGHT : END;
            int light = switch (phase) {
                case 0 -> SolarArc.LIGHT;
                case 1 -> SolarArc.sunlight(0, 1, 0);
                default -> 0;
            };
            int water = phase == 0 && !refill ? 0 : ProcessWater.BUCKET_MB;
            int room = SolarArc.vapourLimit(SolarArc.HEIGHT, 0, water);
            int direct = SolarArc.feedMb(SolarArc.HEIGHT, count, light, 0, water);
            int spare = count * light - direct;
            int need = room - direct;
            boolean open = !locked && (assist || light == 0);
            int step = ThermalSand.exchange(grains, spare, need, open);
            int amount = step * (Math.min(t, to) - from);
            amount = Math.clamp(amount, -(grains / ThermalSand.COST),
                    (ThermalSand.CAPACITY - grains) / ThermalSand.CHARGE);
            grains = ThermalSand.after(grains, amount);
            if (t < to || phase == 2) {
                int flow = t == END ? 0 : ThermalSand.exchange(grains, spare, need, open);
                return new Sample(t, grains, flow, direct, count * light);
            }
        }
        throw new AssertionError();
    }
}
