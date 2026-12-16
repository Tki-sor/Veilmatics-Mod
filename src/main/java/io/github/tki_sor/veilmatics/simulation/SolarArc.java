package io.github.tki_sor.veilmatics.simulation;

/// The field is arranged around an octagonal receiver. Distances on
/// a diagonal are measured in cells along that arm, not metres.
/// No assumptions about a 24,000-tick clock or local time offset.
public final class SolarArc {
    public static final int HEIGHT = 4;
    public static final int REACH = 2 * HEIGHT;
    public static final int RAYS = 8;
    public static final int LIGHT = 8;
    public static final int J_PER_MB = Electrical.STEAM_BATCH_J / ProcessWater.STEAM_MB;
    public static final int MAX_W = Electrical.CABLE_W;
    public static final int STEP = Electrical.TICKS_PER_SECOND;
    public static final int LAYER_J = Electrical.STEAM_BATCH_J / HEIGHT;
    public static final int PANEL_W = LIGHT * J_PER_MB;
    private static final int[] EAST = {0,1,1,1,0,-1,-1,-1};
    private static final int[] SOUTH = {-1,-1,0,1,1,1,0,-1};
    private static final int[] CORNER = {0,1,2,4,5};

    private SolarArc() {}

    public static int east(int ray) { return EAST[ray & 7]; }
    public static int south(int ray) { return SOUTH[ray & 7]; }
    public static int opposite(int ray) { return (ray + 4) & 7; }

    /// Keep the four cells beside the turbine free for valves and cables.
    public static int start(int ray) { return (ray & 1) == 0 ? 2 : 1; }

    /// A reflected ray has to climb at least half its horizontal run.
    public static int reach(int height, int ray) {
        if (height < 1 || height > HEIGHT) return 0;
        return (ray & 1) == 0 ? 2 * height : CORNER[height];
    }

    public static boolean inFocus(int height, int ray, int step) {
        return step >= start(ray) && step <= reach(height, ray);
    }

    public static int sites(int height) {
        return 4 * (Math.max(0, reach(height, 0) - 1) + reach(height, 1));
    }

    /// The aperture and mirror axis both lie ten sixteenths above
    /// their feet. Cover every cell cut by the optical segment, including
    /// steep runs. A ray touching the top face only need not clear that cell.
    public static int low(int height, int distance, int along) {
        return (10 * distance + height * (16 * (distance - along) - 8)) / (16 * distance);
    }

    public static int high(int height, int distance, int along) {
        return (10 * distance + height * (16 * (distance - along) + 8) - 1) / (16 * distance);
    }

    public static int sunlight(double degrees, float rain, float thunder) {
        double sun = Math.cos(Math.toRadians(degrees));
        double weather = (1 - .75 * Math.clamp(rain, 0, 1)) * (1 - Math.clamp(thunder, 0, 1));
        return Math.clamp(Math.round(LIGHT * sun * weather), 0, LIGHT);
    }

    /// Rate integrated over one second. Do not vaporise the last mB
    /// if the drum has fewer than 32 free joules. No fractional debt.
    public static int feedMb(int height, int plates, int sun, int storedJ, int waterMb) {
        int heat = Math.clamp(plates, 0, sites(height)) * Math.clamp(sun, 0, LIGHT);
        return Math.min(heat, vapourLimit(height, storedJ, waterMb));
    }

    public static int vapourLimit(int height, int storedJ, int waterMb) {
        if (height <= 0 || height > HEIGHT || storedJ < 0) return 0;
        int room = (height * LAYER_J - storedJ) / J_PER_MB;
        return Math.max(0, Math.min(MAX_W / J_PER_MB, Math.min(room, waterMb)));
    }

    public static int gauge(int height, int joules, int last) {
        if (joules <= 0 || last <= 0) return 0;
        int capacity = LAYER_J * Math.clamp(height, 1, HEIGHT);
        return 1 + (Math.min(joules, capacity) - 1) * last / capacity;
    }

    /// A focus map has one bit per possible site, in north-clockwise order.
    /// Each 12-bit quadrant has seven in-line and five diagonal mirrors.
    public static long bit(int ray, int step) {
        if (ray < 0 || ray >= RAYS || !inFocus(HEIGHT, ray, step)) return 0;
        return 1L << ((ray / 2) * 12 + (ray & 1) * 7 + step - start(ray));
    }

    public static final int BLOCKED = 1, SHADED = 2, TURNED = 4, PARKED = 8, OFFLINE = 16;

    /// Encoded only for a viewer of the station. No individual mirror positions
    /// are sent over the network, and the station never counts neighbours' arrays.
    public static int encode(int height, int sunlight, int issues) {
        return (height & 7) | (sunlight & 15) << 3 | (issues & 31) << 7;
    }

    public static int height(int data) { return data & 7; }
    public static int strength(int data) { return data >>> 3 & 15; }
    public static int issues(int data) { return data >>> 7 & 31; }

    public static int potential(int outlets, int light) {
        return Math.min(MAX_W, Math.clamp(outlets, 0, sites(HEIGHT)) * Math.clamp(light, 0, LIGHT) * J_PER_MB);
    }
}
