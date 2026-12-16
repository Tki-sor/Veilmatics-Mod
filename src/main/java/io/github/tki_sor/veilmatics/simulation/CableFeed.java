package io.github.tki_sor.veilmatics.simulation;

/// Motion of a piece through the three real openings in a ropeway loader.
/// Values are in sixteenths of a block. The dispatch interval is shorter
/// than one powered stroke; the basket stays parked for the whole handoff.
public final class CableFeed {
    public static final int FEED_TICKS = 4;
    public static final int QUIET_TICKS = 40;
    public static final float OPENING = 4.32F;
    public static final float TRAY = 8.76F;
    public static final float PAN_Z = 7.91F;
    public static final float HEADROOM = 4.12F;
    public static final float PLATFORM = 3.56F;

    private CableFeed() {}

    public static int batch(int setting) {
        return switch (setting) {
            case 0 -> 1;
            case 1 -> 4;
            case 2 -> 8;
            case 3 -> RopeSpan.BATCH;
            default -> throw new IllegalArgumentException("Unknown tray setting");
        };
    }

    /// A full tray waits only for the feed rollers to clear. Without an
    /// incoming piece for two seconds, the remainder may leave as a unit.
    public static int delay(boolean unloading, int count, int limit) {
        return unloading || count >= limit ? FEED_TICKS : QUIET_TICKS;
    }

    public static float pan(float count) {
        return 7.1F - Math.clamp(count, 0, RopeSpan.BATCH) * .124F;
    }

    /// A belt owns a released piece from the centre of the pan. Lift the
    /// leading edge to roller height before it crosses the common seam.
    public static float seated(float position, float halfDepth) {
        float seam = Math.min(halfDepth, TRAY / 32) + 1F / 32;
        float t = Math.clamp((-position - seam) / (.5F - seam), 0, 1);
        return t * t * (3 - 2 * t);
    }

    public static float slide(long elapsed, float partial) {
        float t = Math.clamp((elapsed + partial) / FEED_TICKS, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /// The two low saddle openings are 7.25 px apart. Slide sideways
    /// early, before the travelling edge reaches the middle stile.
    public static float lane(float progress) {
        return Math.min(1, 3.5F * progress);
    }

    public static float stepUp(float progress, int count) {
        // The rear roller lifts the stack over the small brass lip before
        // the station table drops it to the bottom of the carrier.
        float rise = Math.clamp(progress * 5, 0, 1) * Math.clamp((.6F - progress) * 2.5F, 0, 1);
        float seat = Math.clamp((progress - .2F) * 2.5F, 0, 1);
        return pan(count) * (1 - seat) + PLATFORM * seat + 1.7F * rise;
    }

    public static float width(float pressure) {
        return TRAY + (OPENING - TRAY) * pressure;
    }

    /// Let the parcel pass the lower rails before returning to the full
    /// size used by the exposed pan. The last item then exits on a belt.
    public static float sweep(float progress) {
        return Math.clamp((progress - .42F) / .58F, 0, 1);
    }
}
