package io.github.tki_sor.veilmatics.simulation;

public final class HotBlastTest {
    public static void main(String[] args) {
        int n = 0;
        for (int height = 0; height <= 4; ++height) {
            for (int low = 0; low < 2; ++low) {
                var furnace = new HotBlast(height, low == 1);
                for (int credit = 0; credit <= 11; ++credit) {
                    for (int flags = 0; flags < 16; ++flags) {
                        int metal = (flags >> 2) * HotBlast.IRON;
                        int word = furnace.pack(credit, metal, (flags & 1) != 0, (flags & 2) != 0);
                        check(word < 4096 && HotBlast.read(word).equals(furnace));
                        check((word & HotBlast.METAL) == metal && HotBlast.credit(word) == credit);
                        check(((word & HotBlast.POURED) != 0) == ((flags & 1) != 0));
                        check(((word & HotBlast.DROP) != 0) == ((flags & 2) != 0));
                        ++n;
                    }
                }
                if (height == 0 || height > 3) {
                    check(!furnace.ready() && furnace.watts() == 0 && furnace.perMinute() == 0);
                    continue;
                }
                int speed = low == 1 ? 1 : 1 << height - 1;
                check(furnace.ticks() == 40 / speed && furnace.perMinute() == 30 * speed);
                check(furnace.watts() == speed * 500 && furnace.watts() * furnace.ticks() / 20 == HotBlast.WORK_J);
                for (int next = 1; next <= 3; ++next) {
                    var changed = new HotBlast(next, low == 0);
                    int paid = furnace.afterCast(0);
                    check(paid == 5 + 2 * height);
                    for (int i = 1; i < furnace.castsPerFuel(); ++i) paid = changed.afterCast(paid);
                    check(paid == 0);
                    check(changed.afterCast(paid) == changed.castsPerFuel() - 1);
                }
            }
        }
        System.out.printf("HotBlast: %d display states; all 18 live height changes preserve fuel credit%n", n);
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
