package io.github.tki_sor.veilmatics.simulation;

/// Punch one port of a measured, half-second hydraulic roll onto a four-pen
/// contact strip. Each mark is a whole bucket of time, not an invented
/// sub-tick transition. Never convert simultaneous in and out into net flow.
public record HydraulicReed(int first, int last, int port, int gear) {
    private static final int[] STEP_MB = {0, 25, 125, 250, 500};
    public static final int GEARS = STEP_MB.length;
    private static final int MASK = 127;
    private static final int MARK = 0x5200000;

    public boolean fits(FlowChart chart) {
        return first >= 0 && first <= last && last < chart.teeth()
                && port >= 0 && port < FlowChart.PORTS && gear >= 0 && gear < GEARS;
    }

    /// Only this four-parameter cut travels from the reader to the server.
    /// The item, amounts, contact words and duration are server-owned.
    public int pack() { return MARK | first | last << 7 | port << 14 | gear << 17; }

    public static HydraulicReed unpack(int word) {
        if (word >>> 20 != MARK >>> 20) return new HydraulicReed(-1,-1,-1,-1);
        return new HydraulicReed(word & MASK, word >>> 7 & MASK, word >>> 14 & 7, word >>> 17 & 7);
    }

    public int sensitivity() { return STEP_MB[gear]; }

    private int signal(int volume) {
        if (volume == 0) return 0;
        return gear == 0 ? 15 : Math.min(15, Math.ceilDiv(volume, sensitivity()));
    }

    /// Cyan and brass are this face's receipts. When both are silent,
    /// violet means the fitting still worked elsewhere; red means no
    /// measured crossing on any face. Neither word asserts a dry pipe.
    private int levels(FlowChart chart, int tooth) {
        int in = chart.mb(tooth, port, false), out = chart.mb(tooth, port, true);
        if (in > 0 || out > 0) return signal(in) | signal(out) << 4;
        for (int other = 0; other < FlowChart.PORTS; ++other) {
            if (chart.mb(tooth, other, false) > 0 || chart.mb(tooth, other, true) > 0) return 0x0f00;
        }
        return 0xf000;
    }

    public TraceRoll punch(FlowChart chart) {
        if (!fits(chart) || !chart.valid() || FlowChart.SIZE > TraceRoll.CAPACITY
                || FlowChart.SIZE * FlowChart.STEP > TraceRoll.DURATION) return TraceRoll.BLANK;
        var writer = new TraceRoll.Writer(0, levels(chart, first));
        for (int t = first + 1; t <= last; t++) {
            writer.sample((t - first) * FlowChart.STEP, levels(chart, t));
        }
        return writer.tear(chart.stop(last) - first * FlowChart.STEP, TraceRoll.End.HYDRAULIC);
    }
}
