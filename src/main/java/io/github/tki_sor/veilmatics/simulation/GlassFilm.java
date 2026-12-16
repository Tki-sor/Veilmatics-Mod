package io.github.tki_sor.veilmatics.simulation;

/// The two-cell wave is anchored on a world lattice. A faster/slower delivery
/// changes the derivative, never the position. One byte per arm is enough for
/// a correction with at most 1/16 of a model pixel of error, even on long saves.
public final class GlassFilm {
    private static final int[] TICKS = {0,36,26,19,14};

    private GlassFilm() {}

    public static float phase(long tick, float partial, int parity, int rate, int brake, boolean hot, int offset) {
        int step = TICKS[rate] + (hot ? 7 : 0);
        float slip = brake > 0 ? (brake + partial) * (brake + partial) / 16 : 0;
        float head = (Math.floorMod(tick, 2 * step) + partial - slip) / step + parity + offset / 128f;
        return head >= 4 ? head - 4 : head >= 2 ? head - 2 : head < 0 ? head + 2 : head;
    }

    static int handoff(long tick, int offset, int previous, int rate, int brake, boolean hot) {
        if (previous == rate && brake == 0) return offset;
        float from = phase(tick, 0, 0, previous, brake, hot, offset);
        float to = phase(tick, 0, 0, rate, 0, hot, 0);
        return Math.round((from - to) * 128) & 255;
    }
}
