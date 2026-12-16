package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import io.github.tki_sor.veilmatics.simulation.WeirTrial;
import io.github.tki_sor.veilmatics.simulation.WeirTrial.Setup;

public final class WeirTrialTest {
    public static void main(String[] args) {
        var standard = new WeirTrial(new Setup(1,375,false));
        check(standard.at(9).spent()==0);
        check(standard.at(10).blue()==875 && standard.at(10).amber()==0);
        check(standard.at(20).primary()==125 && standard.at(20).overflow()==375);
        check(standard.at(30).primary()==0 && standard.at(30).overflow()==500);
        check(standard.at(100).primary()==375 && standard.at(100).overflow()==125);
        check(standard.at(150).spent()==7500 && standard.at(160).spent()==7625);
        check(standard.at(200).full() && standard.at(200).source()==24375);
        check(standard.comparison().cut() && standard.comparison().amber()<4000);
        for(int mark=0;mark<4;mark++) for(int initial=0;initial<=4000;initial+=25) {
            var low = new WeirTrial(new Setup(mark, initial, false));
            var high = new WeirTrial(new Setup(mark, initial, true));
            check(low.at(200).equals(high.comparison()));
            check(high.at(200).equals(low.comparison()));
            check(low.at(200).full() && high.at(200).blue()==4000);
            for(var model:new WeirTrial[]{low,high}) {
                var old=model.at(0);
                for(int t=10;t<=200;t+=10) {
                    var p=model.at(t);
                    check(p.equals(model.at(WeirTrial.tick(t/200.0))));
                    check(32000+initial==p.source()+p.blue()+p.amber());
                    check(p.primary()==p.blue()-old.blue() && p.overflow()==p.amber()-old.amber());
                    check(p.primary()+p.overflow()<=HeadDrop.STROKE_MB);
                    check(p.primary()>=0 && p.overflow()>=0 && p.blue()<=4000 && p.amber()<=4000);
                    if(old.cut())check(p.overflow()==0);
                    old=p;
                }
            }
        }
    }

    private static void check(boolean pass) {
        if (!pass) throw new AssertionError("Weir trial");
    }
}
