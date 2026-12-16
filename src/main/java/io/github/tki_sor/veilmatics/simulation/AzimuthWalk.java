package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.List;
import static io.github.tki_sor.veilmatics.simulation.SolarArc.*;

/// Twelve graduations per quarter turn. The seven straight tiles address
/// radial sockets 2..8. Two elbows and three diagonals address sockets 1..5.
/// Thus *every* legal mirror has one distinct test point on the walkway.
public record AzimuthWalk(int x, int z, int ray, int step) {
    public static final int QUARTER = 12;
    public static final List<AzimuthWalk> RING = build();

    public int turn() { return ray / 2; }
    public int index() { return (ray & 1) * 7 + step - start(ray); }
    public long socket() { return bit(ray, step); }

    public static AzimuthWalk at(int turn, int index) {
        return RING.get((turn & 3) * QUARTER + index);
    }

    public AzimuthWalk mirror(boolean acrossX) {
        int heading = (acrossX ? -ray : 4 - ray) & 7;
        return at(heading / 2, (ray & 1) == 0 ? 6 - index() : 18 - index());
    }

    private static List<AzimuthWalk> build() {
        List<AzimuthWalk> marks = new ArrayList<>(4 * QUARTER);
        for (int q = 0; q < 4; ++q) {
            int north = 2 * q, right = north + 2;
            for (int i = 0; i < QUARTER; ++i) {
                int side = i - 3;
                int depth = i < 7 ? REACH : 12 - side;
                int ray = north + (i < 7 ? 0 : 1);
                marks.add(new AzimuthWalk(
                        depth * east(north) + side * east(right),
                        depth * south(north) + side * south(right),
                        ray, i < 7 ? i + 2 : i - 6));
            }
        }
        return List.copyOf(marks);
    }
}
