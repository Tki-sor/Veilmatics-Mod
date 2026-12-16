package io.github.tki_sor.veilmatics.simulation;

/// One horizontal ring of neighbours is sufficient for both sides of a roof
/// joint to choose exactly the same opening. Slots are clockwise from north.
/// A solid-looking dry channel is geometry, never a claim of water received.
public final class RainSeam {
    public static final int MOUTH = 4;
    public static final int OUTSIDE = 5;

    public enum Size {
        SPUR(1), RUN(1.375f), MAIN(2.625f), SUMP(3.625f);

        public final float radius;
        Size(float radius) { this.radius = radius; }
    }

    public enum Cut {
        SHEET, STOP, INLET, OUTLET, RECEIVING, POURING;

        public boolean wet() { return this == RECEIVING || this == POURING; }
        public boolean outgoing() { return this == POURING || this == OUTLET; }
    }

    public record Tile(int down, int route, int joins) {
        public boolean accepts(int from) {
            if (route == 0) return false;
            if (down == MOUTH) return true;
            // RainDeck.inlets is relative to downhill: left, right, tail.
            int bit = switch ((from - down) & 3) {
                case 3 -> 1;
                case 1 -> 2;
                case 2 -> 4;
                default -> 0;
            };
            return (joins & bit) != 0;
        }
    }

    public record Edge(Size size, Cut cut) {}

    public static final Tile VOID = new Tile(OUTSIDE, 0, 0);
    public static final Tile DRY = new Tile(MOUTH, 0, 0);
    public static final Tile WET = new Tile(MOUTH, 2, 0);

    private static final Edge[][] EDGES = new Edge[Size.values().length][Cut.values().length];
    static {
        for (var size : Size.values())
            for (var cut : Cut.values()) EDGES[size.ordinal()][cut.ordinal()] = new Edge(size, cut);
    }

    public static Edge between(Tile here, int side, Tile there) {
        int opposite = side ^ 2;
        boolean out = here.down == side;
        boolean in = there.down == opposite;
        if (in == out || there.down == OUTSIDE)
            return edge(Size.SPUR, out ? Cut.STOP : Cut.SHEET);
        var target = out ? there : here;
        int into = out ? side : opposite;
        Size size = target.down == MOUTH ? Size.MAIN : target.down == into ? Size.RUN : Size.SPUR;
        // Even if a neighbour is late across a chunk boundary, a local
        // film and an acknowledged inlet must agree before a ripple crosses.
        boolean wet = (out ? here : there).route > 0 && target.accepts(into ^ 2);
        if (out) return edge(size, wet ? Cut.POURING : Cut.OUTLET);
        return edge(size, wet ? Cut.RECEIVING : Cut.INLET);
    }

    private static Edge edge(Size size, Cut cut) { return EDGES[size.ordinal()][cut.ordinal()]; }

    private RainSeam() {}
}
