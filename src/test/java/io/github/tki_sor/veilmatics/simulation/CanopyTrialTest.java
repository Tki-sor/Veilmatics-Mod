package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;
import static io.github.tki_sor.veilmatics.simulation.CanopyTrial.*;

import java.util.Random;

public final class CanopyTrialTest {
    private static void expect(boolean yes) {
        if (!yes) throw new AssertionError("Canopy film diverged from a one-second receipt");
    }
    public static void main(String[] args) {
        var open = new Settings(DEFAULT_LOW, DEFAULT_HIGH, 0, Settings.seed(1, DEFAULT_WATER), false);
        var rain = new CanopyTrial(open);
        expect(rain.attached() == AREA && rain.exposed() == AREA && rain.potential() == 500);
        expect(rain.at(18./24).volume() == 24000 && rain.at(18./24).catchment().amount() == 500);
        expect(rain.at(19./24).catchment().amount() == 0);
        int near = index(0, 1);
        var covered = new CanopyTrial(open.shade(near));
        expect(covered.attached() == AREA && covered.exposed() == AREA - 1);
        expect((covered.at(.25).catchment().washed() & 1 << near) == 0);
        expect((covered.at(.25).catchment().pouring() & 1 << near) != 0);
        var isolated = new CanopyTrial(open.turn(near).turn(near));
        expect(isolated.attached() == 15 && isolated.potential() == 300);
        expect(isolated.fault(near) && isolated.fault(index(0,2)));
        expect(!isolated.fault(index(1,2)) && !isolated.fault(CENTER));
        var edge = new CanopyTrial(open.turn(index(0,-2)).turn(index(0,-2)));
        expect(edge.fault(index(0,-2)) && !edge.fault(index(-1,-2)));
        expect(new CanopyTrial(open.turn(CENTER)).at(1).volume() == DEFAULT_WATER);
        expect(new CanopyTrial(open.shade(CENTER)).at(.5).catchment().amount() == 480);
        expect(open.turn(CENTER).turn(CENTER).equals(open));
        var lost = new Settings(DEFAULT_LOW, DEFAULT_HIGH, 0, open.tower(), false, 1 << near);
        var dry = new CanopyTrial(lost);
        expect(lost.missing(near) && lost.installed() == 24 && dry.fault(near));
        expect(dry.potential() == 300 && dry.attached() == 15);
        expect((dry.path(index(-2,2)) & 1 << near) != 0);
        expect((dry.at(.25).catchment().pouring() & 1 << near) == 0);
        expect(lost.turn(near).equals(open));
        expect(lost.shade(near).turn(near).equals(open.shade(near)));
        expect(lost.withWater(65_535).initial() == 24_000);
        var naked = new Settings(0, 0, 0, open.tower(), false, ALL);
        expect(naked.installed() == 1 && naked.rainRate() == 20 && !naked.missing(CENTER));
        // Patching an L: the default neighbour has no spout, so the new
        // tile must take the known live alternative without making a loop.
        int elbow = index(-1,1);
        var corner = naked.turn(index(-1,0)).turn(elbow);
        expect(corner.direction(elbow) == 0 && corner.rainRate() == 60);
        expect(corner.turn(CENTER).rainRate() == 0);
        var random = new Random(0x76ab31);
        for (int i = 0; i < 12000; i++) {
            int height = random.nextInt(5), seed = random.nextInt(TowerHead.capacity(height) + 1);
            var plan = new Settings(DEFAULT_LOW, DEFAULT_HIGH, random.nextInt() & ALL, Settings.seed(height, seed), random.nextBoolean(), random.nextInt() & ALL);
            for (int n = 0; n < 12; n++) plan = plan.turn(random.nextInt(AREA));
            var trial = new CanopyTrial(plan);
            expect(trial.potential() == plan.rainRate() && trial.attached() <= plan.installed());
            expect(plan.courses() == height && plan.initial() == seed);
            for (int start = 0; start < AREA; start++) {
                expect((trial.path(start) & 1 << start) != 0);
                expect(((trial.path(start) & HUB) != 0) == trial.connected(start));
                int mask = trial.path(start);
                boolean stops = false;
                while (mask != 0) {
                    stops |= trial.fault(Integer.numberOfTrailingZeros(mask));
                    mask &= mask - 1;
                }
                expect(stops != trial.connected(start));
            }
            int saved = seed;
            for (int second = 0; second <= SECONDS; second++) {
                var q = trial.at((float) second / SECONDS);
                expect(q.second() == second);
                int change = Math.min(plan.capacity() - saved, second == 0 ? 0 : trial.potential());
                expect(q.catchment().amount() == change);
                saved += change;
                expect(saved == q.volume() && saved <= plan.capacity());
                expect((q.catchment().washed() & plan.covers()) == 0);
                expect((q.catchment().pouring() & plan.gaps()) == 0);
            }
        }
        for (int i = 0; i <= 1000; i++) {
            expect((strength(i) > 0) == (i > 0) && (strength(i) == 15) == (i == 1000));
            expect(strength(i + 1) >= strength(i));
        }
        System.out.println("12,000 edited roofs, 300,000 receipts, 1,001 comparator states");
    }
}
