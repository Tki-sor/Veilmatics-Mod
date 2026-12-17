package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.TowerHead.*;

public final class TowerHeadTest {
    public static void main(String[] args) {
        int checked = 0;
        for (int courses = 0; courses <= COURSES; courses++) {
            int cap = capacity(courses);
            for (int floor = 0; floor <= BASE_MB; floor += 1_000) {
                int mark = CisternBalance.mark(cap, floor);
                require(mark >= floor && mark <= cap);
                for (int stored = 0; stored <= cap; stored += 125) {
                    int step = CisternBalance.exchange(stored, cap, floor);
                    require(step % 1_000 == 0 && Math.abs(step) <= 2_000);
                    require(step <= 0 || stored - step >= floor);
                    require(step >= 0 || stored - step <= cap);
                    require(step == 0 ? Math.abs(mark - stored) < 1_000
                            : Math.abs(mark - stored + step) < Math.abs(mark - stored));
                }
            }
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
