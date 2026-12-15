package io.github.tki_sor.veilmatics.simulation;

/// Client-side hydraulic pulse algebra. Six inbound and six outbound bits may be ORed in any
/// order for a single tick. Two real deliveries can oppose one another at just one arm of a tee.
public final class GlassTransit {
    private static final int SIDES = 63;

    private GlassTransit() {}

    public static int route(int side, int branches, boolean reverse) {
        int inlet = side >= 0 && side < 6 ? 1 << side : 0;
        int outlets = branches & SIDES;
        return reverse ? outlets | (inlet << 6) : inlet | (outlets << 6);
    }

    public static int arms(int route) { return (route | route >>> 6) & SIDES; }
    public static int entering(int route) { return route & SIDES; }
    public static int opposing(int route) { return route & route >>> 6 & SIDES; }

    public static float pressure(long now, float partial, long start, long end) {
        float filling = (now - start + partial) / 3f;
        float draining = (end - now - partial) / 8f;
        return Math.clamp(Math.min(filling, draining), 0f, 1f);
    }

    /// Water held by a reservoir is still present before a front arrives, during a pressure
    /// change, and on any unused branch. Skip the stationary pass only if it is fully hidden.
    public static boolean covers(int route, float pressure, int connected) {
        return pressure == 1f && (arms(route) & connected) == connected;
    }
}
