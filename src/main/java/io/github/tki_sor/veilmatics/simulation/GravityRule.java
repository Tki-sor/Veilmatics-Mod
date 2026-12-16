package io.github.tki_sor.veilmatics.simulation;

/// A weight stores four fifths of the energy used to raise it. Track exact
/// fifths of a joule throughout; taking tiny draws must not change efficiency.
public final class GravityRule {
    public static final int LEVELS = 8;
    public static final int LEVEL_J = 2 * Electrical.STORAGE_STEP_J;
    public static final int MAX_J = LEVELS * LEVEL_J;
    public static final int HOIST_J = Electrical.CHARGE_W / 2;
    public static final int MAX_WEIGHT = MAX_J * 5;
    public static final int STEPS = 64;

    private GravityRule() {}

    public enum Phase {
        EMPTY, BRAKE, LOCKED, LOWER, RAISE, FULL, WIND, HELD;

        private static final Phase[] ALL = values();

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

        public int encode(Stack stack) { return stack.height | (stack.latch << 4) | (ordinal() << 8); }

        public static Phase decode(int code) {
            int index = code >>> 8;
            return index < ALL.length ? ALL[index] : EMPTY;
        }
    }

    public record Stack(int height, int latch) {
        public static final Stack EMPTY = new Stack(0, 0);

        public Stack {
            if (height < 0 || height > LEVELS || latch < 0 || latch > height)
                throw new IllegalArgumentException("Latch outside tower");
        }

        public int capacity() { return height * LEVEL_J; }

        public int reserve() { return latch * LEVEL_J; }

        /// If a rail was removed under a suspended load, the brake holds the
        /// original energy until the shaft is rebuilt. Neither refund nor erase it.
        public boolean braked(int weight) { return weight > 5 * capacity(); }

        public int available(int weight) {
            return braked(weight) ? 0 : Math.max(0, weight / 5 - reserve());
        }

        public int request(int weight) {
            int headroom = 5 * capacity() - weight;
            return headroom <= 0 ? 0 : Math.min(HOIST_J, (headroom + 3) / 4);
        }

        public int raised(int weight, int joules) {
            if (joules < 0 || joules > request(weight)) throw new IllegalArgumentException("Overcharge");
            return joules == 0 ? weight : Math.min(5 * capacity(), weight + joules * 4);
        }

        public int lowered(int weight, int joules) {
            if (joules < 0 || joules > available(weight)) throw new IllegalArgumentException("Below safety catch");
            return weight - 5 * joules;
        }

        /// The comparator indicates deliverable energy above the catches. A
        /// forbidden discharge never appears as a spare reserve on a switchboard.
        public int signal(int weight) {
            int supply = available(weight);
            return supply <= 0 ? 0 : 1 + 14 * supply / (capacity() - reserve());
        }

        /// A visual step is one quarter of a texture pixel. Empty/full and
        /// the mechanical stops remain exact; all electrical values stay server-side.
        public int display(int weight) {
            int mark = Math.min(height * STEPS, weight * STEPS / (5 * LEVEL_J));
            return mark | (height << 11) | (latch << 15) | (braked(weight) ? 1 << 19 : 0);
        }
    }

    public static int height(int display) { return (display >>> 11) & 15; }
    public static int latch(int display) { return (display >>> 15) & 15; }
    public static boolean braked(int display) { return (display & (1 << 19)) != 0; }
    public static float blocks(int display) { return (float)(display & 2047) / STEPS; }
}
