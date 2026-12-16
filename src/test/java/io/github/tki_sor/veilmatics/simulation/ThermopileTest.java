package io.github.tki_sor.veilmatics.simulation;

/// A spare joule is real: consuming it twice, discarding it when the hot line
/// runs out or debiting only one side of the machine all fail this test.
public final class ThermopileTest {
    public static void main(String[] args) {
        check(Thermopile.FULL_J == 400_000 && Thermopile.MAX_DELIVERY_J == 2_000);
        check(Thermopile.draw(4000,1000,0,4000,true).deliveredJ() == 0);
        check(Thermopile.draw(4000,1000,0,4000,false).deliveredJ() == 2_000);
        check(Thermopile.draw(3,1,0,1,false).deliveredJ() == 0);
        check(Thermopile.draw(4,0,399,400,true).reserveJ() == 399);
        check(Thermopile.draw(0,0,399,400,false).deliveredJ() == 399);
        check(Thermopile.gauge(4000,1000,0)==15 && Thermopile.gauge(4000,0,0)==0);
        for (int required : new int[]{1, 233, 399, 400, 401, 772, 1_999, 2_000, 2_001}) {
            int water = 4000, lava = 1000, stock = 0, paid = 0, windows = 0;
            while (paid < Thermopile.FULL_J) {
                int before = Thermopile.available(water, lava, stock);
                var draw = Thermopile.draw(water,lava,stock,required,false);
                check(draw.deliveredJ() > 0 && draw.deliveredJ() <= Math.min(required, 2_000));
                paid += draw.deliveredJ();
                stock = draw.reserveJ();
                water -= draw.waterMb();
                lava -= draw.lavaMb();
                check(water == 4*lava && lava >= 0 && stock >= 0 && stock < 400);
                check(before == Thermopile.available(water,lava,stock)+draw.deliveredJ());
                windows++;
            }
            check(paid == 400_000 && stock == 0 && water == 0 && lava == 0);
            check(windows == Math.ceilDiv(400_000, Math.min(2000,required)));
        }
        System.out.println("Thermopile: nine complete hot pots, exact limits and two-fluid conservation passed.");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
