package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.TechnologyLoom.Path;
import io.github.tki_sor.veilmatics.client.TechnologyLoom.Pin;

import java.util.HashSet;
import java.util.List;

import static io.github.tki_sor.veilmatics.client.TechnologyLoom.PITCH;
import static io.github.tki_sor.veilmatics.client.TechnologyLoom.STEP;

/// Screen-free checks for long, merging and branching runs.
public final class TechnologyLoomTest {
    private static Pin pin(String id, int x, int y, String... inputs) {
        return new Pin(id, x * PITCH, y * STEP, List.of(inputs));
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static List<Path> verify(List<Pin> nodes) {
        var routes = TechnologyLoom.weave(nodes);
        require(routes.equals(TechnologyLoom.weave(nodes)));
        int count = 0;
        for (Pin sink : nodes) {
            var ports = new HashSet<Integer>();
            var sources = new HashSet<String>();
            count += sink.inputs().size();
            for (Path path : routes) {
                if (!path.destination().equals(sink.id())) continue;
                require(sink.inputs().contains(path.source()) && sources.add(path.source()));
                require(ports.add(path.inlet()) && Math.abs(path.inlet()) <= 11);
                require(path.channel() > sink.x() - PITCH + 17 && path.channel() < sink.x() - 17);
                var from = nodes.stream().filter(n -> n.id().equals(path.source())).findFirst().orElseThrow();
                for (Pin check : nodes) {
                    if (check.x() <= from.x() || check.x() >= sink.x()) continue;
                    int rail = path.bypass() >= 0 && path.bypass() < check.x() ? path.rail() : from.y();
                    require(Math.abs(rail - check.y()) >= 25);
                }
            }
            require(ports.size() == sink.inputs().size());
        }
        require(count == routes.size());
        return routes;
    }

    public static void main(String[] args) {
        require(verify(List.of()).isEmpty());
        var fork = verify(List.of(pin("source", 0, 2), pin("north", 1, 0, "source"),
                pin("spur", 1, 1, "source"), pin("south", 1, 3, "source")));
        require(fork.stream().map(Path::channel).distinct().count() == 1);
        require(fork.stream().allMatch(Path::junction));
        require(fork.stream().filter(Path::tap).count() == 1);
        require(fork.stream().noneMatch(p -> p.bypass() >= 0));
        for (int gap = 1; gap <= 12; gap++) {
            for (int row = 0; row <= 6; row++) {
                var cross = verify(List.of(pin("a", 0, 2), pin("b", 0, 3), pin("c", 0, 4),
                        pin("blocked", gap, 2), pin("plant", gap, 3, "a"),
                        pin("east", gap + 1, row, "b", "a", "c"),
                        pin("export", gap + 2, 1, "a", "b")));
                require(cross.stream().filter(p -> !p.source().equals("c") && !p.destination().equals("plant"))
                        .allMatch(p -> p.bypass() >= 0 && p.bypass() < p.channel()));
                require(cross.stream().filter(p -> p.bypass() >= 0).map(Path::rail).distinct().count() == 2);
            }
        }
        // Twelve independent rows, adjacent forks and a repeated long
        // prerequisite crossing occupied columns in a 144-node catalogue.
        var atlas = new java.util.ArrayList<Pin>();
        for (int x=0;x<12;x++) {
            for (int y=0;y<12;y++) {
                var inputs = new java.util.ArrayList<String>();
                if (x>0) inputs.add((x-1)+":"+y);
                if (x>1) inputs.add((x-2)+":"+((y+1)%12));
                if (x>3 && y%3==0) inputs.add("0:"+((y+5)%12));
                atlas.add(pin(x+":"+y,x,y,inputs.toArray(String[]::new)));
            }
        }
        var routes = verify(atlas);
        for (var path:routes) if (path.bypass()>=0) {
            int clearance = Math.floorMod(path.rail(), STEP);
            require(clearance>=48 && STEP-clearance>=30);
        }
        System.out.println("Research loom: 84 junction layouts plus a 144-node industrial network passed");
    }
}
