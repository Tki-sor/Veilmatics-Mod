package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;

/// A cold copy's pipe diagram. One crossing contributes two independent nodes,
/// a three-way cock contributes one moving passage. No inventory or world time.
/// A node's slot is the index in the existing survey, not a world coordinate.
public record WaterSketch(List<Node> nodes, List<Edge> edges) {
    public static final int MAX_NODES = ModuleSpan.CELLS * 2;
    public static final int MAX_EDGES = ModuleSpan.CELLS * 3;
    public static final int MINUTE = 60 * Electrical.TICKS_PER_SECOND;
    public static final int PUMP = ProcessWater.PUMP_MB * MINUTE / ProcessWater.PUMP_TICKS;

    public enum Kind {
        PIPE, CROSSING, VALVE, TANK, SPRAY_TANK, RIVER, WORK, SUN, CONDITIONAL, TRANSFER, FILL_DOCK, POUR_DOCK, FILL_CANISTER, POUR_CANISTER;

        public boolean canister() { return this == FILL_CANISTER || this == POUR_CANISTER; }
        public boolean dock() { return this == FILL_DOCK || this == POUR_DOCK || canister(); }

        public boolean bore() { return this == PIPE || this == CROSSING || this == VALVE; }
        public boolean store() { return this == TANK || this == SPRAY_TANK; }
        public boolean source() { return this == RIVER || this == TRANSFER; }
        public boolean load() { return this == WORK || this == SUN || this == CONDITIONAL; }
    }

    /// rating stores the fluid quantity in mB/min (work), mirror count (sun)
    /// or capacity in mB (tank). A locked reserve doesn't pay the running bill.
    public record Node(int slot, Kind kind, int rest, int shift, int rating, int floor, int area) {
        public Node {
            if (slot < 0 || slot >= ModuleSpan.CELLS || (rest & ~63) != 0 || (shift & ~63) != 0
                    || (kind != Kind.VALVE && shift != rest) || rating < 0
                    || rating > (kind.store() ? CisternBalance.MAX_MB : 120_000)
                    || floor < 0 || floor > rating || area < 0 || area > RainDeck.AREA
                    || (!kind.store() && (area != 0 || floor != 0)))
                throw new IllegalArgumentException("Unsupported water fitting");
        }

        public int mask(BitSet thrown) { return thrown.get(slot) ? shift : rest; }
        /// Reversing a dock on paper means trying the other bucket, not
        /// changing a port or asserting that a truck will deliver anything.
        public boolean filling(BitSet toggled) {
            return kind.dock() && (kind == Kind.FILL_DOCK || kind == Kind.FILL_CANISTER) != toggled.get(slot);
        }

        public int draw(Weather sky) {
            return switch (kind) {
                case WORK -> rating;
                case SUN -> SolarArc.potential(rating, sky.light) * 60 / SolarArc.J_PER_MB;
                default -> 0;
            };
        }
    }

    /// Direction ordinal points from first to second; opposite ordinals differ by bit 0.
    public record Edge(int first, int second, int face) {
        public boolean open(List<Node> nodes, BitSet thrown) {
            return (nodes.get(first).mask(thrown) & (1 << face)) != 0
                    && (nodes.get(second).mask(thrown) & (1 << (face ^ 1))) != 0;
        }
    }

    public WaterSketch {
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
        if (nodes.size() > MAX_NODES || edges.size() > MAX_EDGES)
            throw new IllegalArgumentException("Outside water sketch bounds");
        for (var edge : edges)
            if (edge.first < 0 || edge.second < 0 || edge.first >= nodes.size() || edge.second >= nodes.size()
                    || edge.first == edge.second || edge.face < 0 || edge.face >= 6)
                throw new IllegalArgumentException("Invalid water route");
    }

    public enum Weather {
        NOON(0, SolarArc.sunlight(0, 0, 0)),
        RAIN(RainDeck.drops(false), SolarArc.sunlight(0, 1, 0)),
        STORM(RainDeck.drops(true), SolarArc.sunlight(0, 1, 1)),
        NIGHT(0, SolarArc.sunlight(180, 0, 0));

        private final int drops, light;
        Weather(int drops, int light) { this.drops = drops; this.light = light; }
        public int rain(int area) { return area * drops * 60; }
    }

    /// All flows are mB per minute. A negative balance is local to this circuit:
    /// it is never cancelled by spare capacity across a closed leg.
    public record Budget(int pump, int rain, int draw, int usable, int locked) {
        public int balance() { return pump + rain - draw; }
        public int extraPumps() { return Math.ceilDiv(Math.max(0, -balance()), PUMP); }
        public long seconds() { return balance() < 0 ? usable * 60L / -balance() : -1; }
    }

    public record Circuit(List<Integer> members, int bores, int pumps, int loads,
                          int tanks, int area, int capacity, int locked, boolean variable,
                          int filling, int pouring, int minimumDraw) {
        public boolean shortReservoir() { return capacity - locked < minimumDraw; }
        public boolean tooLong() { return bores > ProcessWater.PIPE_LIMIT; }
    }

    public Budget budget(Circuit circuit, Weather weather, boolean powered, boolean full) {
        int rain = 0, draw = circuit.filling;
        for (int index : circuit.members) {
            var part = nodes.get(index);
            if (part.kind.store() && part.rating > part.floor) rain += weather.rain(part.area);
            draw += part.draw(weather);
        }
        return new Budget(powered ? PUMP * circuit.pumps : 0, rain, draw,
                full ? circuit.capacity - circuit.locked : 0, circuit.locked);
    }

    /// Re-run when a valve or bucket is changed on paper. Isolated pipe offcuts have no
    /// budget. A disconnected machine or a capped tank still gets its own page.
    public List<Circuit> circuits(BitSet thrown) {
        int[] parent = new int[nodes.size()];
        for (int i = 0; i < parent.length; i++) parent[i] = i;
        for (var edge : edges)
            if (edge.open(nodes, thrown))
                parent[root(parent, edge.first)] = root(parent, edge.second);
        var lists = new LinkedHashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < parent.length; i++)
            lists.computeIfAbsent(root(parent, i), k -> new ArrayList<>()).add(i);

        var output = new ArrayList<Circuit>();
        for (var entries : lists.values()) {
            int pipes = 0, pumps = 0, loads = 0, tanks = 0, capacity = 0, held = 0, area = 0;
            boolean conditional = false;
            int filling = 0, pouring = 0, minimumDraw = 0;
            for (int i : entries) {
                var n = nodes.get(i);
                if (n.kind.bore()) pipes++;
                if (n.kind.load()) loads++;
                if (n.kind.dock()) {
                    if (n.filling(thrown)) {
                        filling += n.rating;
                        // The largest single withdrawal must fit above the
                        // cutoff. Docks can alternate; do not sum their lots.
                        minimumDraw = Math.max(minimumDraw, n.kind.canister()
                                ? ProcessWater.CANISTER_MB : ProcessWater.BUCKET_MB);
                        loads++;
                    } else {
                        pouring += n.rating;
                        conditional = true;
                    }
                }
                if (n.kind == Kind.RIVER) pumps++;
                if (n.kind.store()) {
                    tanks++;
                    capacity += n.rating;
                    held += n.floor;
                    area += n.area;
                }
                if (n.kind == Kind.TRANSFER || n.kind == Kind.CONDITIONAL || n.kind == Kind.SPRAY_TANK) conditional = true;
            }
            if (pumps + loads + tanks > 0 || pouring > 0)
                output.add(new Circuit(List.copyOf(entries), pipes, pumps, loads, tanks, area,
                        capacity, held, conditional, filling, pouring, minimumDraw));
        }
        return List.copyOf(output);
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}
