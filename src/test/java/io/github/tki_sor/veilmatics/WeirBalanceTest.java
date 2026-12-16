package io.github.tki_sor.veilmatics;

import static io.github.tki_sor.veilmatics.simulation.WeirBalance.*;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import java.util.Random;

public final class WeirBalanceTest {
    private static void check(boolean b) { if (!b) throw new AssertionError("weir"); }
    public static void main(String[] args) {
        Outlet line = new Outlet(4_000,8);
        check(split(16_000,16_000,line,line,125).equals(new Split(125,375,true)));
        check(split(16_000,16_000,line,line,0).equals(new Split(0,500,false)));
        check(split(16_000,16_000,line,new Outlet(1,8),0).equals(new Split(499,1,false)));
        check(split(16_000,16_000,new Outlet(4000,-50),line,150).equals(new Split(0,500,true)));
        check(split(16_000,1,line,line,900).equals(new Split(1,0,true)));
        check(shortfall(1000,760,4000)==240 && shortfall(4000,1100,1000)==0);
        Random rng = new Random(371585);
        for(int i=0;i<60000;i++) {
            int src=rng.nextInt(48001), cap=rng.nextInt(src+1);
            var a = new Outlet(rng.nextInt(9000), rng.nextInt(128)-96);
            var b = new Outlet(rng.nextInt(9000), rng.nextInt(128)-96);
            int need = rng.nextInt(a.room()+1);
            int x=0,y=0;
            boolean first=need>0 && b.room()>0;
            for(int k=0;k<2;k++) {
                boolean main = (k==0)==first;
                var pipe=main?a:b;
                int allowed=main&&first?need:pipe.room();
                for(int n=0; n<allowed && x+y<Math.min(cap,500) && HeadDrop.steps(src-x-y,pipe.delta16())>0;n++) {
                    if(main)x++;else y++;
                }
            }
            check(split(src,cap,a,b,need).equals(new Split(x,y,first)));
        }
        System.out.println("Weir: 60,000 dual crest trips agree millibucket by millibucket");
    }
}
