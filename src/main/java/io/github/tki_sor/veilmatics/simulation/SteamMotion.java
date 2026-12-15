package io.github.tki_sor.veilmatics.simulation;

/// A displayed revolution represents one second at rated load. This is only
/// interpolation of paid work. It never runs machinery or fills a buffer.
public final class SteamMotion {
    private static final int PER_TURN_J = Electrical.STEAM_W;
    private SteamMotion() {}

    /// Carry an unfinished stroke forward when another consumer draws mid-window.
    /// Fields are bounded even when clients load a stale or malformed update.
    public static int stroke(int previousJ, long ticks, int deliveredJ) {
        if (ticks < 0 || ticks >= PowerWindow.TICKS) previousJ = 0;
        int unapplied = Math.round(outstanding(previousJ, ticks));
        return Math.clamp(unapplied + (long) Math.max(0, deliveredJ), 0, PER_TURN_J);
    }

    public static float radians(int remainingJ, int strokeJ, float ticksSinceDraw) {
        float spent = Electrical.STEAM_BATCH_J - Math.clamp(remainingJ, 0, Electrical.STEAM_BATCH_J);
        // Each boiler charge is a whole number of turns. Passing through empty
        // and firing the next charge cannot teleport a spoke across the dial.
        return (spent - outstanding(strokeJ, ticksSinceDraw)) * (2f * (float) Math.PI / PER_TURN_J);
    }

    private static float outstanding(int strokeJ, float age) {
        return Math.clamp(strokeJ, 0, PER_TURN_J) * (1f - Math.clamp(age / PowerWindow.TICKS, 0f, 1f));
    }
}
