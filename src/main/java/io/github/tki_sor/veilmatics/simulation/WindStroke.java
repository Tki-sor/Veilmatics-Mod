package io.github.tki_sor.veilmatics.simulation;

/// A wind head turns only for work the server actually delivered. Each paid
/// grid step keeps the rotor moving for that step, not indefinitely. One
/// mechanical stroke recharges over the full dry / rainy cycle. Off load, the
/// blades coast for eight ticks and stop wherever the last paid stroke ended.
public final class WindStroke {
    public static final int COAST = 8;
    private static final int TURN = 1920;
    private static final int DRY = TURN / (Electrical.windCycleTicks(false) / 4);
    private static final int WET = TURN / (Electrical.windCycleTicks(true) / 4);
    private static final int SPROCKET = 48;
    private long tick = -1;
    private int angle, span, speed = DRY, teeth;
    private boolean wide;

    public boolean drive(long now, boolean raining, boolean stroke) {
        return drive(now, raining, stroke, false);
    }

    public boolean drive(long now, boolean raining, boolean stroke, boolean wide) {
        if (now < 0) return false;
        int duration = stroke ? Electrical.windCycleTicks(raining, wide) : PowerWindow.TICKS;
        if (tick == now && span >= duration) return false;
        advance(now);
        this.wide = wide;
        span = duration;
        speed = (raining ? WET : DRY) / (wide ? 2 : 1);
        return true;
    }

    public boolean brake(long now) {
        if (!loaded(now)) return false;
        advance(now);
        span = 0;
        return true;
    }

    private void advance(long now) {
        angle = at(now, 0);
        teeth = Math.round(extension(now, 0) * SPROCKET);
        tick = now;
    }

    public boolean loaded(long now) {
        return tick >= 0 && now >= tick && now - tick < span;
    }

    /// Three telescoping foils, six drive ticks out and twelve under spring
    /// return. The rack holds through the coast so closely spaced steps join.
    public float extension(long now, float partial) {
        if (!wide || tick < 0) return 0;
        float elapsed = Math.clamp(now - tick, 0L, span + COAST + 12L) + Math.clamp(partial, 0f, 1f);
        float latch = Math.min(SPROCKET, teeth + Math.min(elapsed, span) * 8);
        return Math.max(0, latch - Math.max(0, elapsed - span - COAST) * 4) / SPROCKET;
    }

    public float turns(long now, float partial) {
        return (float) at(now, partial) / TURN;
    }

    private int at(long now, float partial) {
        if (tick < 0 || now < tick) return angle;
        float elapsed = Math.min(now - tick, span + COAST) + Math.clamp(partial, 0f, 1f);
        float coast = Math.clamp(elapsed - span, 0f, (float) COAST);
        float travel = Math.min(elapsed, span) + coast * (1 - coast / (2 * COAST));
        return (angle + Math.round(travel * speed)) % TURN;
    }

    /// Original 20 bits keep their meaning. Wide runners also transmit their
    /// rack position at the last hand-off. No new ticking block entity.
    public int packet() {
        return angle | span << 11 | (speed * (wide ? 2 : 1) == WET ? 1 << 19 : 0)
                | (wide ? 1 << 20 | teeth << 21 : 0);
    }

    public long epoch() { return tick; }

    public void restore(long epoch, int packet) {
        tick = Math.max(-1L, epoch);
        angle = (packet & 2047) % TURN;
        wide = (packet & 1 << 20) != 0;
        teeth = wide ? Math.min(SPROCKET, packet >>> 21 & 63) : 0;
        span = Math.min(Electrical.windCycleTicks(false, wide), packet >> 11 & 255);
        speed = ((packet & 1 << 19) != 0 ? WET : DRY) / (wide ? 2 : 1);
    }
}
