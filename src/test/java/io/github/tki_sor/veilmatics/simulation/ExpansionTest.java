package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.Expansion.*;

public final class ExpansionTest {
    public static void main(String[] args) {
        check(FEED_MB * ADMISSIONS == ProcessWater.STEAM_MB);
        check(RATED_W==8000 && BATCH_J==40000 && EXPANDED_J==5000);
        check(draw(3300,4000,0,true).equals(new Draw(0,3300,0)));
        check(draw(3300,4001,5000,true).equals(new Draw(0,3300,0)));
        check(draw(3300,4000,0,false).equals(new Draw(3300,0,0)));
        check(draw(3300,750,5000,false).equals(new Draw(750,2550,0)));
        check(draw(0,1,5000,false).equals(new Draw(1,4999,5000)));
        check(gauge(0)==0 && gauge(1)==1 && gauge(4999)==15);
        for (boolean high : new boolean[] {false,true}) {
            int output = high ? BATCH_J : Electrical.STEAM_BATCH_J;
            for (int request : new int[] {1, 250, 331, 500, 1000, 2000, 3000, 3999, 4000}) {
                int sum=0, count=0, pocket=0;
                while (sum<output) {
                    var d=draw(pocket,request,count==ADMISSIONS ? 0 : delivered(high),false);
                    check(d.deliveredJ()>0 && d.deliveredJ()<=request);
                    check(d.reserveJ()<EXPANDED_J && d.reserveJ()>=0);
                    if (d.admittedJ()>0) count++;
                    pocket = d.reserveJ();
                    sum += d.deliveredJ();
                    check(sum+pocket==count*delivered(high));
                }
                check(pocket==0 && sum==output && count==ADMISSIONS);
            }
        }
        System.out.println("Compound steam: 18 full charges, idle, legacy carry and trip limits passed.");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
