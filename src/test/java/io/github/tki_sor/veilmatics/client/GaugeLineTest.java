package io.github.tki_sor.veilmatics.client;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.RailShape;

final class GaugeLineTest {
    private GaugeLineTest() {}

    static void run() {
        var origin = new BlockPos(-4, 70, 5);
        var raised = origin.offset(4, 1, 2);
        java.util.function.Predicate<BlockPos> seat = p -> p.equals(raised)
                || !p.equals(raised.below()) && p.getY() == origin.getY();
        var bridge = GaugeLine.plot(List.of(origin, raised), List.of(), true, seat);
        var reverse = GaugeLine.plot(List.of(raised, origin), List.of(), false, seat);
        require(bridge.points().equals(reverse.points().reversed()), "deck must be reversible");
        require(bridge.points().stream().allMatch(seat), "follow real deck");
        require(GaugeLine.shape(bridge.points(), 5) == RailShape.ASCENDING_SOUTH, "climb after turn");
        require(GaugeLine.plot(List.of(origin, raised), List.of(), true,
                p -> seat.test(p) && !p.equals(raised)).equals(GaugeLine.plot(List.of(origin, raised), List.of(), true)),
                "absent support retains geometric profile");
        int count = 0;
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                if (x == 0 && z == 0) continue;
                int span = Math.abs(x) + Math.abs(z);
                int cols = x == 0 || z == 0 ? span : span - 1;
                for (int y = -cols - 1; y <= cols + 1; y++) {
                    var dest = origin.offset(x, y, z);
                    for (var across : List.of(true, false)) {
                        var line = GaugeLine.plot(List.of(origin, dest), List.of(), across);
                        count++;
                        if (Math.abs(y) > cols) {
                            require(line.issue().fault() == GaugeLine.Fault.RISE, "slope on corner");
                            continue;
                        }
                        var path = line.points();
                        require(!line.overflow() && !line.issue().blocked() && path.size() == span + 1, "bad span");
                        require(path.getFirst().equals(origin) && path.getLast().equals(dest), "lost endpoint");
                        var reversed = GaugeLine.plot(List.of(dest, origin), List.of(), !across);
                        require(path.reversed().equals(reversed.points()), "reversal changed the bed");
                        int climbs = 0;
                        int turns = 0;
                        for (int i = 0; i < path.size(); i++) {
                            var a = GaugeLine.shape(path, i);
                            require(a == GaugeLine.shape(reversed.points(), span - i), "reversal changed shape");
                            if (a.isSlope()) climbs++;
                            if (GaugeLine.turn(path, i)) {
                                require(!a.isSlope(), "slope on bend");
                                turns++;
                            }
                        }
                        require(climbs == Math.abs(y) && turns == span - cols, "missing curve or gradient");
                    }
                }
            }
        }
        require(count > 4_000, "insufficient coverage");
        var turns = GaugeLine.plot(List.of(origin, origin.offset(2, 0, -1), origin.offset(5, 0, -3)), List.of(false, true), true);
        require(!turns.issue().blocked() && GaugeLine.shape(turns.points(), 1) == RailShape.SOUTH_EAST
                && GaugeLine.shape(turns.points(), 6) == RailShape.NORTH_WEST, "pinned corners");
        fault(GaugeLine.Fault.RISE, origin, origin.above());
        fault(GaugeLine.Fault.RETURN, origin, origin.north(), origin);
        fault(GaugeLine.Fault.VALLEY, origin, origin.east().below(), origin.east(2));
        fault(GaugeLine.Fault.BRANCH, origin, origin.east(2), origin.east(2).south(), origin.south());
        var longLine = GaugeLine.plot(List.of(origin, origin.south(100_000)), List.of(), false);
        require(longLine.overflow() && longLine.points().size() == BuildRoute.MAX_CELLS, "unbounded preview");
        System.out.println("GaugeLine: " + count + " reversible profiles + pins + protected junctions");
    }

    private static void fault(GaugeLine.Fault issue, BlockPos... pins) {
        var line = GaugeLine.plot(List.of(pins), List.of(), true);
        require(line.issue().fault() == issue, "unhandled " + issue);
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
