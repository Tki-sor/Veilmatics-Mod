package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.TowerHead.*;

public final class TowerHeadTest {
    public static void main(String[] args) {
        int checked = 0;
        for (int courses = 0; courses <= COURSES; courses++) {
            int cap = capacity(courses);
            double previous = -1;
            for (int total = 0; total <= cap; total++) {
                int sum = 0, top = wet(total);
                for (int i = 0; i <= COURSES; i++) {
                    int slice = slice(total, i);
                    if (i < top) require(slice == (i == 0 ? BASE_MB : COURSE_MB));
                    if (i > top) require(slice == 0);
                    sum += slice;
                }
                require(sum == total && top <= courses);
                require(surface(total) >= previous && surface(total) < top + 1);
                require(period(total) == new int[]{20,16,14,12,10}[top]);
                if (top == 0) require(surface(total) == ReserveGlass.surface(total));
                previous = surface(total);
                checked++;
            }
        }
        System.out.println(checked + " levels: continuous rising head, conserved slices and relief cadence");
    }
    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Header pressure");
    }
}
