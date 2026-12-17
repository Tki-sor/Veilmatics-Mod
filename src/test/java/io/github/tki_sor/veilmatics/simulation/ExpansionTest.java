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
        route();
        pressure();
        header();
        System.out.println("Compound steam: 18 full charges, idle, legacy carry, all 256 grades, 1022 stepped twin trials, turns and rate limits passed.");
    }

    private static void header() {
        int combinations=0;
        for (int fill=0;fill<=PressureBank.SLOTS;fill++) {
            for (int mask=0;mask<1<<fill;mask++) {
                var vessel=new PressureBank(fill,mask,PressureBank.NONE,PressureBank.NONE);
                for (boolean open:new boolean[]{false,true}) {
                    var sample=new SteamTrial(vessel,open);
                    int work=0, full=0;
                    for (int i=0;i<SteamTrial.PEAK_WINDOWS;i++) {
                        var phase=sample.trace(i);
                        check(!phase.stored() || open);
                        check(phase.aJ()>=0 && phase.bJ()>=0 && phase.aJ()<=PowerWindow.LINE_J && phase.bJ()<=PowerWindow.LINE_J);
                        check(phase.valveA()!=SteamTrial.PRESSED || phase.valveB()!=SteamTrial.PRESSED);
                        if (phase.watts()==RATED_W*2) full+=SteamTrial.PERIOD;
                        work+=phase.aJ()+phase.bJ();
                        check(work==phase.deliveredJ());
                        check(work+phase.remainingJ()==BATCH_J+vessel.energyJ());
                    }
                    check(full==sample.bothTicks());
                    check(sample.totalJ()==work && sample.at(1).watts()==0);
                    if (!open) check(work==BATCH_J && sample.at(1).bank().equals(vessel));
                    combinations++;
                }
            }
        }
        var peak=new SteamTrial(SteamTrial.initial(8),true);
        check(peak.trace(0).valveA()==SteamTrial.DRAWN && peak.trace(0).valveB()==SteamTrial.PRESSED);
        check(peak.trace(1).valveA()==SteamTrial.PRESSED && peak.trace(1).valveB()==SteamTrial.DRAWN);
        check(combinations==1022 && peak.bothTicks()==100 && peak.totalJ()==80_000);
    }

    private static void pressure() {
        for (int bits=0;bits<1<<ADMISSIONS;bits++) {
            var drum=PressureBank.EMPTY;
            int charged=0;
            for (int slot=0;slot<ADMISSIONS;slot++) {
                int impulse=delivered((bits & 1<<slot)!=0);
                charged+=impulse;
                drum=drum.fill(impulse);
                check(drum.energyJ()==charged);
                check(PressureBank.read(drum.packed()).equals(drum));
            }
            check(drum.full() && drum.grades()==bits);
            check(drum.fill(EXPANDED_J)==drum && drum.analog()>0 && drum.analog()<=15);
            int returned=0;
            for (int i=0;i<ADMISSIONS;i++) {
                long now=(i/2)*10L+((i&1)==0 ? 9 : 10);
                int grade=delivered((bits&1<<i)!=0);
                check(drum.peek(now)==grade && drum.peek(now)==grade);
                drum=drum.release(now);
                returned+=grade;
                check(returned+drum.energyJ()==charged);
                drum=PressureBank.read(drum.packed(),drum.previous(),drum.latest());
                if ((i&1)!=0) {
                    check(drum.peek(now)==0 && drum.release(now)==drum);
                    check(drum.peek(now+8)==0);
                }
            }
            check(drum.energyJ()==0 && drum.analog()==0 && drum.strokes()==0);
            check(drum.peek(999)==0 && drum.release(999)==drum);
            check(drum.fill(4001)==drum && drum.fill(0)==drum);
            check(drum.fill(STANDARD_J).fill(EXPANDED_J).grades()==2);
        }
        var twin=PressureBank.EMPTY.fill(EXPANDED_J).fill(STANDARD_J).fill(EXPANDED_J);
        check(!twin.secondValve(20));
        twin=twin.release(20);
        check(twin.secondValve(20) && twin.secondValve(29) && !twin.secondValve(30));
        twin=twin.release(20);
        check(twin.peek(29)==0 && twin.peek(30)==EXPANDED_J);
        check(PressureBank.read(0xfff).energyJ()==BATCH_J);
        check(!PressureBank.read(0xfff).canCondense());
        // The live boiler can switch to recirculation even while a mixed
        // drum is finishing old strokes. Water follows the FIFO, not the tap.
        for (int sequence=0;sequence<(1<<PressureBank.SLOTS);++sequence) {
            var bank=PressureBank.EMPTY;
            for (int i=0;i<PressureBank.SLOTS;i++) bank=bank.fill(EXPANDED_J,(sequence & (1<<i))!=0);
            check(bank.full() && bank.energyJ()==BATCH_J);
            for (int i=0;i<PressureBank.SLOTS;i++) {
                bank=PressureBank.read(bank.packed(),bank.previous(),bank.latest(),bank.wetMask());
                check(bank.canCondense()==((sequence & (1<<i))!=0));
                bank=bank.release(i*10);
            }
            check(!bank.canCondense() && bank.wetMask()==0);
        }
        check(!PressureBank.EMPTY.fill(STANDARD_J,true).canCondense());
    }

    private static void route() {
        check(!SteamCourse.valid(0L));
        check(!SteamCourse.valid(7L | (1L<<3)));
        for (int a=0;a<SteamCourse.FACES;a++) {
            long first = SteamCourse.extend(0L,a);
            check(!SteamCourse.valid(first));
            for (int b=0;b<SteamCourse.FACES;b++) {
                long turn = SteamCourse.extend(first,b);
                check(SteamCourse.valid(turn)==((a^1)!=b));
                if ((a^1)==b) continue;
                for (int i=1;i<=SteamCourse.REACH;i++) {
                    check(SteamCourse.valid(turn));
                    check(SteamCourse.steps(turn)==i+1 && SteamCourse.face(turn,i)==b);
                    check(SteamCourse.face(turn,0)==a && SteamCourse.face(turn,i+1)<0);
                    if (i<SteamCourse.REACH) turn=SteamCourse.extend(turn,b);
                }
                check(!SteamCourse.valid(turn | 1L<<51));
            }
        }
        for (int index=0;index<SteamCourse.REACH;index++) {
            for (int tick=0;tick<10;tick++) {
                float p=SteamCourse.plume(tick,index,true);
                check(p>=0 && p<1);
                check(Math.abs(p-SteamCourse.plume(tick+10,index,true))<.00001f);
                check(SteamCourse.plume(tick+.25f,index,false) == SteamCourse.plume(tick+.25f,index+1,true));
                float drift = SteamCourse.plume(tick+.5f,index,true) - p;
                if (drift < 0) drift++;
                check(Math.abs(drift * SteamCourse.PITCH - 1) < .00001f);
            }
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
