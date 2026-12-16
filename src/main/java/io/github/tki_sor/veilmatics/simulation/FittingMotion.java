package io.github.tki_sor.veilmatics.simulation;

/// Tool coordinates are sixteenths of a block around the die centre. The
/// tool visits real occupied positions in the stencil, even for offset or
/// sparse recipes. Nothing here supplies power or advances a recipe.
public final class FittingMotion {
    private FittingMotion() {}

    public record Pose(float x, float z, float depth) {}

    /// Lift a set off the lower locator before its leading edge crosses the
    /// raised die. Its top stays under the crossbar throughout the slide.
    public record Dock(float remaining, float height) {}

    public static Dock dock(float age, int vertical) {
        float t = age / 7;
        if (vertical != 0) {
            float descent = 1 - ease(t);
            return new Dock(descent, (16 * vertical - 2) * descent);
        }
        return new Dock(1 - ease((t - .14F) / .75F),
                -2 + 2.56F * ease(t / .24F) - .56F * ease((t - .74F) / .26F));
    }

    /// The last piece the conveyor has not taken remains on this lip.
    /// The x flanks are offset beyond the gantry rails. Vertical hatches
    /// rise above or retract into the near rail, leaving the die visible.
    public record Lip(float x, float y, float z, int dx, int dy, int dz) {
        public static final float WIDTH = 1.90F, HEIGHT = .72F;

        /// The detent withdraws before an accepted piece crosses the seam.
        /// Catch it again before the next dispatch, not during its passage.
        public static float open(float age) {
            return ease(age / .6F) * (1 - ease((age - 8.8F) / 1.2F));
        }

        /// An enclosed store has no receiver renderer. Let its wall occlude
        /// the last piece on the slide. Queued pieces start at the stop.
        public static float intoStore(float age, boolean freshStamp) {
            return (8 - 6.64F + WIDTH / 2 + .04F) * ease((age - (freshStamp ? 6 : .6F)) / 2.8F);
        }

        public static boolean visible(float age, boolean freshStamp) {
            return age >= 0 && age < (freshStamp ? 8.8F : 3.4F);
        }

        public float cargoX(float age) { return x * ease((age - 1.6F) / 3.5F); }
        public float cargoZ(float age) { return z * ease((age - 1.6F) / 3.5F); }

        /// The bottom of the load, not its arbitrary model origin.
        public float cargoY(float age) {
            float shift = dy > 0 ? (age - 2) / 1.6F : (age - 4.8F) / 1.2F;
            return 6 + (y + .02F - 6) * ease(shift);
        }
    }

    private static final Lip[] LIPS = {
            makeLip(-1, 0, 0), makeLip(1, 0, 0), makeLip(0, -1, 0),
            makeLip(0, 1, 0), makeLip(0, 0, -1), makeLip(0, 0, 1)
    };

    public static Lip lip(int dx, int dy, int dz) {
        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1)
            throw new IllegalArgumentException("One axis required");
        return LIPS[(dx != 0 ? 0 : dy != 0 ? 2 : 4) + (dx + dy + dz > 0 ? 1 : 0)];
    }

    private static Lip makeLip(int dx, int dy, int dz) {
        return new Lip(dx * 6.64F, dy == 0 ? 4.71F : dy < 0 ? 4.32F : 6.32F,
                dz < 0 ? -6.64F : 6.64F, dx, dy, dz);
    }

    private static final Pose HOME = new Pose(-4F, -6.25F, 0F);

    /// A jig has a set of nine pockets, not necessarily a solid rectangle.
    /// The shuttle locates the first, centre and last fastenings in order.
    /// Once the last position is reached the die can hold at bottom dead
    /// centre without inventing a second pass on a brownout or full outlet.
    public static Pose sample(int stencil, float paid, float credit, float stamped, float incoming) {
        int mask = stencil & 0x1ff;
        if (mask == 0) return HOME;
        int last = 31 - Integer.numberOfLeadingZeros(mask);
        boolean receipt = stamped >= 0 && stamped < 1;
        boolean sliding = incoming >= 0 && incoming < 1;
        if (receipt || sliding) {
            // A fresh set can be transferred on the very tick that the
            // preceding one is stamped. Lift the punch, then meet the new
            // one at its prepaid position; do not jump from stroke to stroke.
            float age = receipt ? stamped : incoming;
            Pose next = index(mask, last, credit);
            float x = receipt ? column(last) : HOME.x;
            float z = receipt ? row(last) : HOME.z;
            float sweep = ease((age - .17F) / .83F);
            float depth = receipt ? 1 - ease(age / .17F) : 0;
            depth += next.depth * ease((age - .87F) / .13F);
            return new Pose(x + (next.x - x) * sweep, z + (next.z - z) * sweep, depth);
        }
        return index(mask, last, paid);
    }

    private static Pose index(int mask, int last, float paid) {
        if (paid <= 0) return HOME;
        int first = Integer.numberOfTrailingZeros(mask);
        int centre = mask;
        for (int i = Integer.bitCount(mask) >> 1; i > 0; --i) centre &= centre - 1;
        centre = Integer.numberOfTrailingZeros(centre);
        float t = Math.min(3F, paid * 4);
        int from = t <= 1 ? -1 : t <= 2 ? first : centre;
        int to = t <= 1 ? first : t <= 2 ? centre : last;
        float x = from < 0 ? HOME.x : column(from);
        float z = from < 0 ? HOME.z : row(from);
        float advance = ease((t - (t <= 1 ? 0 : t <= 2 ? 1 : 2)) / .8F);
        return new Pose(x + (column(to) - x) * advance, z + (row(to) - z) * advance,
                ease((t - 2.8F) / .2F));
    }

    private static float column(int slot) { return (slot % 3 - 1) * 4F; }
    private static float row(int slot) { return (slot / 3 - 1) * 4F; }
    private static float ease(float t) {
        t = Math.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }
}
