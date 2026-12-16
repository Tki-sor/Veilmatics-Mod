package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.TrialDial.*;
import java.util.Random;

public final class TrialDialTest {
    public static void main(String[] args) {
        check(!duration(0) && !duration(199) && !duration(201) && !duration(1201));
        var dice = new Random(1171);
        int frames = 0;
        for (int duration : new int[]{QUICK, MINUTE}) {
            for (int run = 0; run < 128; run++) {
                var meter = new TrialDial(duration,0,false);
                int[] units = new int[COLUMNS], work = new int[COLUMNS];
                for (int tick = -2; tick < duration+2; tick++) {
                    int count = dice.nextInt(8), joules = dice.nextInt(4001);
                    check(meter.collect(tick,12,count) && meter.receive(tick,joules));
                    meter.glance(tick,Delay.INPUT,21);
                    meter.glance(tick,Delay.OUTPUT,0);
                    if (tick >= 0 && tick < duration) {
                        int slot = tick*COLUMNS/duration;
                        units[slot] += count;
                        work[slot] += joules;
                        frames++;
                    }
                }
                var copy = meter.snapshot();
                int pieces=0, power=0;
                for (int i = 0; i < COLUMNS; i++) {
                    check(copy.marks().get(i).equals(new Mark(units[i],work[i])));
                    pieces+=units[i];
                    power+=work[i];
                }
                check(copy.pieces() == pieces && copy.joules() == power);
                check(copy.meanWatts(duration) == 20L*power/duration && copy.wired());
                check(copy.missing() == 21 && copy.held() == duration/LOOK && copy.samples() == copy.held());
                check(!meter.collect(4,44,2) && !meter.receive(2,-1) && !meter.collect(2,12,Integer.MAX_VALUE));
                check(meter.snapshot().equals(copy));
            }
        }
        var shaft = new TrialDial(QUICK,47,false);
        check(shaft.collect(-1,3,1) && shaft.collect(QUICK,4,1) && shaft.collect(0,47,2));
        var stamp = shaft.snapshot();
        check(stamp.meanWatts(QUICK) == -1 && !stamp.wired() && stamp.pieces() == 2);
        shaft.glance(9,Delay.INPUT,5);
        shaft.glance(19,Delay.INPUT,3);
        shaft.glance(29,Delay.SHAFT,0);
        var pair = shaft.snapshot();
        check(pair.why() == Delay.INPUT && pair.held() == 2 && pair.missing() == 3 && pair.materialHits() == 1);
        shaft.glance(39,Delay.OUTPUT,0);
        shaft.glance(49,Delay.OUTPUT,0);
        shaft.glance(59,Delay.OUTPUT,0);
        var jam = shaft.snapshot();
        check(jam.why() == Delay.OUTPUT && jam.missing() == 0 && jam.materialHits() == 0);
        check(!shaft.product(13) && shaft.product(0) && shaft.product(47));
        check(stamp.samples()==0 && pair.samples()==3 && jam.samples()==6);
        System.out.println("Matched station timers: " + frames + " receipt ticks, product change, stalls and exact bin boundaries.");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Trial dial lost a receipt");
    }
}
