package io.github.tki_sor.veilmatics.simulation;

/// A single pressure wave, encoded from the consumer back to the boiler.
/// Each turn costs three bits. Zero ends the route, 1..6 describe faces;
/// no position, fluid inventory or per-segment packet is needed.
public final class SteamCourse {
    public static final int REACH = 16;
    public static final int SEARCH = 64;
    public static final int LIFE = PowerWindow.TICKS;
    public static final int PITCH = 2 * LIFE;
    public static final int FACES = 6;

    private SteamCourse() {}

    public static long extend(long path, int face) {
        if (face<0 || face>=FACES) throw new IllegalArgumentException("Bad face");
        int steps = steps(path);
        if (steps>REACH) throw new IllegalArgumentException("Route full");
        return path | ((long)(face + 1) << (steps*3));
    }

    public static int steps(long path) {
        return (66 - Long.numberOfLeadingZeros(path)) / 3;
    }

    public static int face(long path, int step) {
        if (step<0 || step>REACH) return -1;
        return (int)(path >>> (3*step) & 7) - 1;
    }

    public static boolean valid(long path) {
        int n = steps(path);
        if (n<2 || n>REACH+1) return false;
        for (int i=0; i<n; i++) {
            int side = face(path,i);
            if (side<0 || side>=FACES || i>0 && side==(face(path,i-1)^1)) return false;
        }
        return true;
    }

    /// The wave advances two model pixels per tick. Index zero is next to
    /// the source: the outlet of one sleeve and the inlet of the next must
    /// always see the very same crest, even beyond a bend or a shared tee.
    public static float plume(float clock, int index, boolean inlet) {
        int edge = inlet ? index : index + 1;
        double turn = (2.0 * clock - 16 * edge) / PITCH;
        return (float) (turn - Math.floor(turn));
    }
}
