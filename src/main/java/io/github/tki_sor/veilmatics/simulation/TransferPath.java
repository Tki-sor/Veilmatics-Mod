package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// A reusable, directed view of one observed network. Upstream walks never turn into
/// an unrelated output at a junction, and downstream walks never enter a sibling source.
/// The world, chunk data and equipment inventories are not accessed here.
public final class TransferPath {
    private static final int EDGES = CircuitTrace.LIMIT;
    private static final int NODES = 2 * EDGES;
    private static final int TABLE = 2 * Integer.highestOneBit(2 * NODES);

    private final long[] keys = new long[NODES];
    private final int[] lookup = new int[TABLE];
    private final int[] sources = new int[EDGES], sinks = new int[EDGES];
    private final int[] incoming = new int[NODES], outgoing = new int[NODES];
    private final int[] received = new int[NODES], delivered = new int[NODES];
    private final int[] nextIn = new int[EDGES], nextOut = new int[EDGES];
    private final int[] depth = new int[NODES], queue = new int[NODES], steps = new int[EDGES];
    private int nodes, count;
    private int selected = -2, alternate = -1;

    public void clear() {
        Arrays.fill(lookup, 0);
        nodes = count = 0;
        selected = -2;
    }

    public int size() {
        return count;
    }

    /// Dense indices for the lifetime of this observation only. The renderer
    /// can project shared joints once without another position lookup.
    public int vertices() { return nodes; }
    public int source(int link) { return sources[link]; }
    public int sink(int link) { return sinks[link]; }
    public int vertex(long address) { return node(address, false); }

    /// Whether a link is represented in either direction. A physical join can carry
    /// another medium, or reverse, inside a single meter window.
    public boolean spans(long a, long b) {
        int i = node(a, false);
        if (i < 0) return false;
        for (int e = incoming[i]; e >= 0; e = nextIn[e]) if (keys[sources[e]] == b) return true;
        for (int e = outgoing[i]; e >= 0; e = nextOut[e]) if (keys[sinks[e]] == b) return true;
        return false;
    }

    /// Returns the edge's index. Two readings of the same link may have separate metadata.
    public int add(long from, long to) {
        return add(from, to, 0);
    }

    /// The flow is per observation interval, always positive in the supplied direction.
    /// At a split, no one outbound edge needs to carry as much as the common feed.
    public int add(long from, long to, int flow) {
        if (flow < 0) throw new IllegalArgumentException("Negative transfer");
        if (count == EDGES || from == to) return -1;
        int a = node(from, true), b = node(to, true);
        delivered[a] = sum(delivered[a], flow);
        received[b] = sum(received[b], flow);
        sources[count] = a;
        sinks[count] = b;
        nextOut[count] = outgoing[a];
        nextIn[count] = incoming[b];
        outgoing[a] = incoming[b] = count;
        steps[count] = 0;
        selected = -2;
        return count++;
    }

    private static int sum(int previous, int amount) {
        return (int) Math.min(Integer.MAX_VALUE, (long) previous + amount);
    }

    public int received(long key) {
        int index = node(key, false);
        return index < 0 ? 0 : received[index];
    }

    public int delivered(long key) {
        int index = node(key, false);
        return index < 0 ? 0 : delivered[index];
    }

    /// Do not count the same material or charge both entering and leaving a junction.
    public int throughput(long key) {
        int index = node(key, false);
        return index < 0 ? 0 : Math.max(received[index], delivered[index]);
    }

    public int sourceThroughput(int link) {
        int index = sources[link];
        return Math.max(received[index], delivered[index]);
    }

    private int node(long key, boolean insert) {
        long mixed = (key ^ (key >>> 33)) * 0xff51afd7ed558ccdL;
        int slot = (int) (mixed ^ (mixed >>> 33)) & (TABLE - 1);
        while (lookup[slot] != 0) {
            int i = lookup[slot] - 1;
            if (keys[i] == key) return i;
            slot = (slot + 1) & (TABLE - 1);
        }
        if (!insert) return -1;
        keys[nodes] = key;
        incoming[nodes] = outgoing[nodes] = -1;
        received[nodes] = delivered[nodes] = 0;
        lookup[slot] = nodes + 1;
        return nodes++;
    }

    public boolean select(long key) {
        return focus(node(key, false), -1);
    }

    /// Looking directly at a crossover may highlight both separate circuits.
    /// Looking at either load must still visit only its own supply.
    public boolean selectBoth(long key, long second) {
        return focus(node(key, false), node(second, false));
    }

    private boolean focus(int start, int other) {
        if (selected != start || alternate != other) {
            selected = start;
            alternate = other;
            Arrays.fill(steps, 0, count, 0);
            if (start >= 0) {
                walk(start, true);
                walk(start, false);
            }
            if (other >= 0 && other != start) {
                walk(other, true);
                walk(other, false);
            }
        }
        return start >= 0 || other >= 0;
    }

    private void walk(int start, boolean upstream) {
        Arrays.fill(depth, 0, nodes, 0);
        queue[0] = start;
        depth[start] = 1;
        int end = 1;
        for (int i = 0; i < end; i++) {
            int at = queue[i];
            for (int edge = upstream ? incoming[at] : outgoing[at]; edge >= 0;
                    edge = upstream ? nextIn[edge] : nextOut[edge]) {
                int step = depth[at];
                if (steps[edge] == 0 || step < Math.abs(steps[edge])) steps[edge] = upstream ? -step : step;
                int next = upstream ? sources[edge] : sinks[edge];
                if (depth[next] != 0) continue;
                depth[next] = step + 1;
                queue[end++] = next;
            }
        }
    }

    /// Negative for a feeder, positive for a delivery, zero for an unrelated run.
    public int step(int index) {
        return steps[index];
    }
}
