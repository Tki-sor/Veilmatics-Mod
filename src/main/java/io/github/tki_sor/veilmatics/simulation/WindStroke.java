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
    private long tick = -1;
    private int angle, span, speed = DRY;

    public boolean drive(long now, boolean raining, boolean stroke) {
        if (now < 0) return false;
        int duration = stroke ? Electrical.windCycleTicks(raining) : PowerWindow.TICKS;
        if (tick == now && span >= duration) return false;
        angle = at(now, 0);
        tick = now;
        span = duration;
        speed = raining ? WET : DRY;
        return true;
    }

    public boolean brake(long now) {
        if (!loaded(now)) return false;
        angle = at(now, 0);
        tick = now;
        span = 0;
        return true;
    }

    public boolean loaded(long now) {
        return tick >= 0 && now >= tick && now - tick < span;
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

    /// Origin in 1/1920 revolutions, duration in ticks, and one weather bit.
    /// No world or hidden inventory information is sent to observers.
    public int packet() {
        return angle | span << 11 | (speed == WET ? 1 << 19 : 0);
    }

    public long epoch() { return tick; }

    public void restore(long epoch, int packet) {
        tick = Math.max(-1L, epoch);
        angle = (packet & 2047) % TURN;
        span = Math.min(Electrical.windCycleTicks(false), packet >> 11 & 255);
        speed = (packet & 1 << 19) != 0 ? WET : DRY;
    }
}
