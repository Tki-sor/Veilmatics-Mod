package io.github.tki_sor.veilmatics.simulation;

import io.github.tki_sor.veilmatics.simulation.WaterSketch.Edge;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Kind;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Node;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Weather;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

public final class WaterSketchTest {
    private static final int N = 4, S = 8, W = 16, E = 32;

    private static Node part(int slot, Kind kind, int mask, int rating) {
        return new Node(slot, kind, mask, mask, rating, 0, 0);
    }

    private static void check(boolean good) {
        if (!good) throw new AssertionError();
    }

    private static void crossing() {
        var model = new WaterSketch(List.of(
                part(0, Kind.RIVER, E, 0),
                part(1, Kind.CROSSING, W|E, 0),
                part(1, Kind.CROSSING, N|S, 0),
                part(2, Kind.WORK, W, 7500),
                part(3, Kind.WORK, N, 7500),
                new Node(4, Kind.TANK, S, S, 16000, 15000, 0)),
                List.of(new Edge(0,1,5), new Edge(1,3,5), new Edge(2,4,3), new Edge(2,5,2)));
        var groups = model.circuits(new BitSet());
        check(groups.size() == 2);
        var over = model.budget(groups.getFirst(),Weather.NOON,true,true);
        var under = model.budget(groups.getLast(),Weather.NOON,true,true);
        check(over.balance() == 7500 && under.balance() == -7500 && under.extraPumps() == 1);
        check(under.seconds() == 8 && over.seconds() == -1);
        check(model.budget(groups.getFirst(), Weather.RAIN,false,true).seconds() == 0);
    }

    private static void sky() {
        var graph = new WaterSketch(List.of(new Node(0, Kind.TANK, E, E, 32000, 2000, 25),
                part(1, Kind.SUN, W, 32)),List.of(new Edge(0,1,5)));
        var group = graph.circuits(new BitSet()).getFirst();
        check(graph.budget(group,Weather.NOON,true,true).seconds() == 120);
        check(graph.budget(group,Weather.NOON,true,false).seconds() == 0);
        check(graph.budget(group,Weather.RAIN,true,true).balance() == 30000 - 3840);
        check(graph.budget(group,Weather.STORM,true,true).balance() == 60000);
        check(graph.budget(group,Weather.NIGHT,false,true).balance() == 0);
        var sealed = new WaterSketch(List.of(new Node(0,Kind.TANK,E,E,16000,16000,25)),List.of());
        check(sealed.budget(sealed.circuits(new BitSet()).getFirst(),Weather.RAIN,true,true).balance() == 0);
    }

    private static void toggles() {
        var nodes = new ArrayList<Node>();
        var edges = new ArrayList<Edge>();
        nodes.add(part(0,Kind.RIVER,E,0));
        for (int i = 1; i <= 12; i++) {
            nodes.add(new Node(i, Kind.VALVE, W|E, W|S, 0, 0, 0));
            edges.add(new Edge(i-1, i, 5));
            edges.add(new Edge(i, i+12, 3));
        }
        for (int i = 1; i <= 12; i++) nodes.add(part(i+12,Kind.WORK,N,i*100));
        nodes.add(part(25,Kind.WORK,W,7500));
        edges.add(new Edge(12,25,5));
        var model = new WaterSketch(nodes, edges);
        for (int mask = 0; mask < 4096; mask++) {
            var paper = BitSet.valueOf(new long[]{mask * 2L});
            int first = mask == 0 ? 7500 : 100 * (1 + Integer.numberOfTrailingZeros(mask));
            var groups = model.circuits(paper);
            check(groups.size() == 13 && groups.getFirst().pumps() == 1);
            check(model.budget(groups.getFirst(),Weather.NOON,true,true).draw() == first);
            int demand = 0;
            for (var group : groups) demand += model.budget(group,Weather.RAIN,false,false).draw();
            check(demand == 15300);
        }
    }

    private static void pipeLimit() {
        var line = new ArrayList<Node>();
        var ends = new ArrayList<Edge>();
        line.add(part(0, Kind.RIVER, E, 0));
        for (int i = 1; i < ModuleSpan.CELLS; i++) {
            line.add(part(i, Kind.PIPE, W|E, 0));
            ends.add(new Edge(i-1, i, 5));
            var chain = new WaterSketch(line, ends).circuits(new BitSet()).getFirst();
            check(chain.bores() == i && chain.tooLong() == (i > ProcessWater.PIPE_LIMIT));
        }
    }

    private static void reclaimedWater() {
        // The supply drawing must never get a self-sustaining water source.
        for (int height = 0; height <= Reflux.SECTIONS; ++height) {
            int fraction = height == 0 ? 0 : height == 1 ? 40 : height == 2 ? 60 : 80;
            check(Reflux.percent(height) == fraction);
            int water = ProcessWater.BUCKET_MB;
            while (water > 0) {
                int reclaimed = Reflux.capture(water, height, 0);
                check(reclaimed == water * fraction / 100 && reclaimed < water);
                water = reclaimed;
            }
        }
        check(Reflux.capture(500, 3, Reflux.HOLD_MB - 7) == 7);
        check(Reflux.capture(500, 3, Reflux.HOLD_MB) == 0);
        check(Reflux.capture(-1, 3, 0) == 0);
        check(Reflux.stroke(137, 28) == 28 && Reflux.stroke(137, 0) == 0);
        check(Reflux.stroke(400, 750) == 250 && Reflux.stroke(150, 750) == 150);
        check(Reflux.comparator(0) == 0 && Reflux.comparator(Reflux.HOLD_MB) == 15);
    }

    private static void canisterLoop() {
        var drawing = new WaterSketch(List.of(
                part(0, Kind.FILL_DOCK, E, 30_000),
                part(1, Kind.PIPE, W|N|E, 0),
                part(2, Kind.FILL_CANISTER, W, 60_000),
                new Node(3, Kind.TANK, S, S, 8_000, 5_000, 0)),
                List.of(new Edge(0,1,5), new Edge(1,2,5), new Edge(1,3,2)));
        var flipped = new BitSet();
        var source = drawing.circuits(flipped).getFirst();
        check(source.filling() == 90_000 && source.minimumDraw() == 4_000 && source.shortReservoir());
        flipped.set(2);
        var port = drawing.circuits(flipped).getFirst();
        check(port.filling() == 30_000 && port.pouring() == 60_000 && port.minimumDraw() == 1_000);
        check(!port.shortReservoir() && port.variable());
    }

    private static void bucketLoop() {
        var drawing = new WaterSketch(List.of(
                part(0, Kind.RIVER, E, 0),
                part(1, Kind.PIPE, W|N|E, 0),
                part(2, Kind.FILL_DOCK, W, 30_000),
                new Node(3, Kind.TANK, S, S, 8_000, 7_000, 0),
                part(4, Kind.POUR_DOCK, E, 30_000),
                part(5, Kind.WORK, W, 12_000)),
                List.of(new Edge(0,1,5), new Edge(1,2,5), new Edge(1,3,2), new Edge(4,5,5)));
        var controls = new BitSet();
        var runs = drawing.circuits(controls);
        check(runs.size() == 2);
        var source = runs.getFirst();
        var receiving = runs.getLast();
        check(!source.shortReservoir() && !source.variable() && source.loads() == 1);
        check(drawing.budget(source, Weather.NOON, true, true).balance() == WaterSketch.PUMP - 30_000);
        check(receiving.pouring() == 30_000 && receiving.variable());
        check(drawing.budget(receiving, Weather.NOON, true, true).balance() == -12_000);
        controls.set(4);
        var reversed = drawing.circuits(controls).getLast();
        check(reversed.shortReservoir() && reversed.loads() == 2);
        check(drawing.budget(reversed, Weather.NOON, true, true).balance() == -42_000);
        controls.set(2);
        var fresh = drawing.circuits(controls).getFirst();
        check(fresh.filling() == 0 && fresh.loads() == 0 && fresh.variable());
        check(drawing.budget(fresh, Weather.NOON, false, true).balance() == 0);
    }

    private static void jacketFeeds() {
        var nodes = List.of(part(0,Kind.FURNACE,E,10_000), part(1,Kind.JACKET,W,0),
                part(2,Kind.JACKET,W,0),part(3,Kind.RIVER,E,0),part(4,Kind.RIVER,W,0),
                part(5,Kind.PIPE,W|E,0));
        var upper = List.of(new Edge(3,5,5),new Edge(5,1,5));
        var graph = new WaterSketch(nodes,upper);
        var groups = graph.circuits(new BitSet());
        var fed = groups.stream().filter(g -> g.bores()==1).findFirst().orElseThrow();
        check(fed.loads()==1 && fed.furnaceDraw()==10_000 && fed.sharedDraw()==0);
        var both = new ArrayList<>(upper);
        both.add(new Edge(5,2,5));
        var same = new WaterSketch(nodes,both).circuits(new BitSet());
        check(same.stream().mapToInt(WaterSketch.Circuit::loads).sum()==1);
        both.add(new Edge(0,4,5));
        var split = new WaterSketch(nodes,both).circuits(new BitSet());
        check(split.size()==2 && split.stream().allMatch(g -> g.pumps()==1 && g.loads()==1 && g.variable()
                && g.furnaceDraw()==0 && g.sharedDraw()==10_000));
    }

    public static void main(String[] args) {
        jacketFeeds();
        bucketLoop();
        canisterLoop();
        reclaimedWater();
        crossing();
        sky();
        toggles();
        pipeLimit();
        System.out.println("Water drawing: return limits, 4096 valve states, split crossing, four skies and all pipe lengths passed.");
    }
}
