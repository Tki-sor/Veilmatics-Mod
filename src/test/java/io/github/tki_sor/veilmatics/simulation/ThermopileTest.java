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
        measureBench();
        System.out.println("Thermopile: nine complete hot pots, exact limits and two-fluid conservation passed.");
    }

    private static void measureBench() {
        var full = new ThermalBench(4_000,1_000,0,4_000);
        check(full.seconds()==100 && full.ticks(false)==2_000 && full.ticks(true)==100);
        check(full.at(.625).equals(new ThermalBench(1500,375,0,4000)));
        var idle = new ThermalBench(4000,1000,200,0);
        check(!idle.active() && idle.at(1).equals(idle));
        var reclaimed = new ThermalBench(253,510,133,1000);
        check(reclaimed.reserveJ() == 25_333);
        check(reclaimed.at(1).equals(new ThermalBench(1,447,0,1000)));
        for (int i=0;i<=1000;i++) {
            var left = reclaimed.at(i/1000.0);
            check(left.reserveJ() + (int)(i / 1000.0 * reclaimed.reserveJ()) == reclaimed.reserveJ());
            check(left.waterMb() == reclaimed.waterMb() - 4*(reclaimed.lavaMb()-left.lavaMb()));
        }

        // The ladle needs a full bucket's worth of space at once. In
        // particular, a coincident water connection must transfer nothing.
        for (int a=0;a<=1000;a+=25) for (int b=0;b<=1000;b+=25) {
            for (int bits=0;bits<4;bits++) {
                var p = new ThermalBench.Pour(a,b,(bits&1)!=0,(bits&2)!=0);
                boolean moves = bits==2 && a+b<=1000;
                check(p.open()==moves);
                check(p.leftShare()+p.rightShare()==(moves?1000:0));
                check(p.leftShare()+a<=1000 && p.rightShare()+b<=1000);
                if (moves) check(a>=b?p.leftShare()+a==1000:p.rightShare()+b==1000);
            }
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
