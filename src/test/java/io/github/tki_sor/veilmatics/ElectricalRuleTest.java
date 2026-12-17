package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.press.RollPass;

import io.github.tki_sor.veilmatics.simulation.CapacitorRun;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ThermalStrip;
import io.github.tki_sor.veilmatics.simulation.YardBeam;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FeederShare;
import io.github.tki_sor.veilmatics.simulation.FlywheelRule;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import io.github.tki_sor.veilmatics.simulation.SpanLoss;
import io.github.tki_sor.veilmatics.simulation.AzimuthWalk;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import io.github.tki_sor.veilmatics.simulation.SolarOptics;
import io.github.tki_sor.veilmatics.simulation.SolarBench;
import io.github.tki_sor.veilmatics.simulation.AfterglowTrial;
import io.github.tki_sor.veilmatics.simulation.FeederTrial;
import io.github.tki_sor.veilmatics.simulation.ThermalSand;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.simulation.DemandTape;
import io.github.tki_sor.veilmatics.simulation.DemandTrial;
import io.github.tki_sor.veilmatics.simulation.TransferContacts;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import io.github.tki_sor.veilmatics.simulation.MoonBench;
import java.util.Arrays;
import java.util.Random;

public final class ElectricalRuleTest {
    private ElectricalRuleTest() {}

    private static void feederTrial() {
        var lone = FeederTrial.run(new FeederTrial.Plan(20, false, false, false, 4, 4, 4, 4));
        var dual = FeederTrial.run(new FeederTrial.Plan(20, true, false, false, 4, 4, 4, 4));
        var fallback = FeederTrial.run(new FeederTrial.Plan(20, true, true, true, 4, 4, 4, 4));
        if (lone.received() != 30400 || fallback.received() != 30400 || dual.received() != 62560
                || fallback.secondJ() != 0 || fallback.shortfall() != 33600)
            throw new AssertionError("20-block corridor");
        var stranded = FeederTrial.run(new FeederTrial.Plan(60, true, false, false, 0, 4, 3, 0));
        var crossed = FeederTrial.run(new FeederTrial.Plan(60, true, false, true, 0, 4, 3, 0));
        if (stranded.paid() != 0 || crossed.sharedJ() != 24000 || crossed.baseJ() != 0)
            throw new AssertionError("cross feed");
        Random sample = new Random(1729);
        for (int i = 0; i < 8000; ++i) {
            var p = new FeederTrial.Plan(2 + sample.nextInt(63), sample.nextBoolean(), sample.nextBoolean(),
                    sample.nextBoolean(), sample.nextInt(5), sample.nextInt(5), sample.nextInt(5), sample.nextInt(5));
            var r = FeederTrial.run(p);
            if (r.loss() < 0 || r.shortfall() < 0 || r.received() < r.sharedJ() || !p.tied() && r.sharedJ() != 0
                    || !p.connected() && r.paid() != 0 || !p.boosted() && (r.topJ() != 0 || r.secondJ() != 0)
                    || r.baseJ() > p.low() * 8000 || r.topJ() > p.high() * 8000
                    || r.firstJ() > p.mill() * 8000 || r.secondJ() > p.pump() * 8000)
                throw new AssertionError("budget " + p);
            int lost = r.baseJ() - SpanLoss.output(r.baseJ(), p.length(), 0, p.boosted())
                    + r.topJ() - SpanLoss.output(r.topJ(), p.length(), 0, p.boosted());
            if (r.loss() != lost) throw new AssertionError("accumulated fractions " + r);
        }
    }

    private static void afterglow() {
        for (int mirrors = 0; mirrors <= 48; ++mirrors)
            for (int mode = 0; mode < 8; ++mode) {
                boolean wet = (mode & 1) != 0, assist = (mode & 2) != 0, locked = (mode & 4) != 0;
                int grains = 0;
                for (int t = 0; t <= AfterglowTrial.END; ++t) {
                    var result = AfterglowTrial.at(mirrors, wet, assist, locked, t);
                    int light = t < 125 ? 8 : t < 150 ? 2 : 0;
                    int cap = t < 125 && !wet ? 0 : 250;
                    int direct = Math.min(mirrors * light, cap);
                    int move = t == 275 ? 0 : ThermalSand.exchange(grains, mirrors * light - direct, cap - direct,
                            !locked && (assist || light == 0));
                    if (result.grains() != grains || result.direct() != direct || result.change() != move
                            || result.millibuckets() != direct - Math.min(move, 0) || result.power() > 8000)
                        throw new AssertionError("sun trial at " + t + " for " + mirrors + " / " + mode);
                    grains = ThermalSand.after(grains, move);
                }
            }
        if (AfterglowTrial.at(41, true, false, false, 125).usableSeconds() >= 125
                || AfterglowTrial.at(42, true, false, false, 125).usableSeconds() != 125
                || AfterglowTrial.at(10, false, false, false, 125).usableSeconds() != 125)
            throw new AssertionError("critical mirror counts");
    }

    private static void moonBench() {
        for (int count = 1; count <= PhaseWheel.SEATS; count++) for (boolean high : new boolean[]{false,true}) {
            int last = 0, ticks = MoonBench.duration(count,high);
            int horizon = MoonBench.dawn(count);
            if (ticks != horizon + count * (high ? 50 : 100) + PowerWindow.TICKS) throw new AssertionError();
            for (int t = 0; t <= ticks; t++) {
                MoonBench.State s = MoonBench.read(count,high,t);
                int charged = Math.min(count,t/MoonCycle.cellChargeTicks());
                int expected = charged * Electrical.CELL_BATCH_J;
                int step = s.paidJ()-last;
                if (PhaseWheel.cells(s.wheel()) != count || s.paidJ() + s.remainingJ() != expected
                        || s.reserveJ() < 0 || s.reserveJ() >= Electrical.CELL_BATCH_J
                        || step < 0 || step > PowerWindow.LINE_J || t <= horizon && s.paidJ() != 0
                        || s.stroke() < 0 || s.night() != (t < horizon)
                        || t == horizon && PhaseWheel.charged(s.wheel()) != count
                        || t == ticks && s.remainingJ() != 0)
                    throw new AssertionError("Day shift replay " + count + "/" + high + "/" + t + ": " + s);
                last = s.paidJ();
            }
        }
    }

    private static void optics() {
        check(SolarOptics.exposure(-1L, 4, 0, 200) == 0);
        check(SolarOptics.exposure(0L, 4, 8, 200) == 0);
        check(SolarOptics.glow(0) == 0 && SolarOptics.glow(2_001) == 2
                && SolarOptics.glow(6_000) == 3 && SolarOptics.glow(6_001) == 4);
        long idle = SolarOptics.exposure(1L << 47, 4, 8, 0);
        check(idle < 0 && SolarOptics.tracks(idle, 7, 5, 4)
                && !SolarOptics.tracks(idle, 6, 8, 4) && SolarOptics.collected(idle) == 0);
        long dialSites = 0;
        var occupied = new java.util.HashSet<Integer>();
        var last = AzimuthWalk.RING.getLast();
        for (var tile : AzimuthWalk.RING) {
            check(AzimuthWalk.at(tile.turn(), tile.index()) == tile);
            check(occupied.add(tile.x() + 20 * tile.z()));
            check(Math.max(Math.abs(tile.x() - last.x()), Math.abs(tile.z() - last.z())) == 1);
            check(tile.socket() != 0 && (dialSites & tile.socket()) == 0);
            var turn = AzimuthWalk.at(tile.turn() + 1, tile.index());
            check(turn.x() == -tile.z() && turn.z() == tile.x());
            check(turn.ray() == (tile.ray() + 2) % 8 && turn.step() == tile.step());
            for (boolean x : new boolean[]{false, true}) {
                var flipped = tile.mirror(x);
                check(flipped.x() == (x ? -tile.x() : tile.x()) && flipped.z() == (x ? tile.z() : -tile.z()));
                check(flipped.mirror(x) == tile);
            }
            dialSites |= tile.socket();
            last = tile;
        }
        check(Long.bitCount(dialSites) == SolarArc.sites(SolarArc.HEIGHT));
        int opened = 0;
        for (int ray = 0; ray < SolarArc.RAYS; ray++) {
            if (SolarOptics.opening(ray, 2, .14) == 1) opened++;
            for (int d = SolarArc.start(ray); d <= SolarArc.reach(4, ray); d++) {
                long seat = SolarArc.bit(ray, d);
                long one = SolarOptics.exposure(seat, 4, 2, 45);
                check(SolarOptics.sun(one) == 2 && SolarOptics.collected(one) == 64);
                check(SolarOptics.tracks(one, ray, d, 4) && !SolarOptics.tracks(one, ray, d, 3));
                check(SolarOptics.aim(ray, d, 4, 180, true).opening() == 0);
                int sx = d * SolarArc.east(ray), sz = d * SolarArc.south(ray);
                double length = Math.sqrt(sx * sx + sz * sz + 16);
                // Reflect an incident ray through both physical axes. Each
                // mirror must meet the crown rather than an arbitrary sky point.
                for (int sun = -70; sun <= 70; sun += 5) {
                    var pose = SolarOptics.aim(ray, d, 4, sun, true);
                    double pitch = Math.toRadians(pose.pitch()), roll = Math.toRadians(pose.roll());
                    double nx = -Math.sin(roll), ny = Math.cos(roll) * Math.cos(pitch);
                    double nz = Math.cos(roll) * Math.sin(pitch);
                    double x = Math.sin(Math.toRadians(sun)), y = -Math.cos(Math.toRadians(sun));
                    double k = 2 * (x * nx + y * ny);
                    check(Math.abs(x - k * nx - sx / length) < 1e-6);
                    check(Math.abs(y - k * ny - 4 / length) < 1e-6);
                    check(Math.abs(-k * nz - sz / length) < 1e-6);
                }
            }
        }
        check(opened > 0 && opened < SolarArc.RAYS);
        for (int n = 1; n <= 384; ++n) {
            long word = SolarOptics.exposure(-1, 4, 8, n);
            check(SolarOptics.sun(word) == 8 && SolarOptics.collected(word) == n * 32);
            check(SolarOptics.glow(n * 32) == Math.min(4, (n * 32 + 1999) / 2000));
        }
    }

    private static void sundial() {
        long previous = 0;
        for (int h = 1; h <= SolarArc.HEIGHT; ++h) {
            long valid = SolarBench.available(h);
            if ((previous & valid) != previous || Long.bitCount(valid) != SolarArc.sites(h))
                throw new AssertionError("missing mirror arc");
            previous = valid;
        }
        long all = 0;
        for (int east = -9; east <= 9; ++east)
            for (int south = -9; south <= 9; ++south) {
                long slot = SolarBench.socket(east, south);
                if (slot == 0) continue;
                if ((all & slot) != 0 || SolarBench.tier(slot) <= 0) throw new AssertionError("duplicate");
                all |= slot;
                for (int dx = -2; dx <= 2; ++dx)
                    for (int dy = -2; dy <= 2; ++dy) {
                        double px = SolarBench.X + 5 * east + dx + .5;
                        double py = SolarBench.Y + 5 * south + dy + .5;
                        if (SolarBench.underPointer(px, py) != slot || SolarBench.rim(px, py))
                            throw new AssertionError("overlapping dial");
                    }
            }
        if (all != previous || SolarBench.watts(all, 4, SolarBench.light(.5, false)) != 8000
                || SolarBench.watts(all, 4, SolarBench.light(.5, true)) != 3072
                || SolarBench.watts(all, 1, SolarBench.light(.5, false)) != 2048
                || SolarBench.watts(all, 2, SolarBench.light(0, false)) != 0)
            throw new AssertionError("receiver rating");
        for (int deg = 0; deg < 360; ++deg) {
            double x = SolarBench.X + .5 - SolarBench.ORBIT * Math.sin(Math.toRadians(deg));
            double y = SolarBench.Y + .5 + SolarBench.ORBIT * Math.cos(Math.toRadians(deg));
            if (!SolarBench.rim(x, y) || Math.abs(SolarBench.phaseAt(x, y) - deg / 360d) > 1.0E-8)
                throw new AssertionError("celestial scrubber");
        }
    }

    private static void reserveRelay() {
        var meter = new DemandWatch();
        meter.sample(8000);
        meter.sample(8000);
        meter.sampleReserve(32_000, 64_000);
        check(!meter.shed() && meter.reserve() && meter.watts() == 0);
        meter.sampleReserve(32_001, 64_000);
        meter.sampleReserve(32_000, 64_000);
        check(!meter.shed());
        meter.sampleReserve(28_000, 64_000);
        check(meter.shed() && meter.peak() == 3500 && meter.comparator() == 7);
        for (int i = 0; i < 5; i++) meter.sampleReserve(38_400, 64_000);
        meter.sampleReserve(0, 0);
        var plate = new DemandWatch();
        plate.receive(meter.face());
        check(plate.incomplete() && plate.reserve() && plate.peak() == 3500);
        check(meter.shed() && plate.reading() == 4800 && plate.threshold() == 4000);
        for (int i = 0; i < 5; i++) meter.sampleReserve(38_400, 64_000);
        check(meter.shed());
        meter.sampleReserve(38_400, 64_000);
        check(!meter.shed());
        meter.clearPeak();
        meter.sampleReserve(64_000, 16_000);
        check(meter.comparator() == 15 && meter.peak() == 4800);
        meter.sample(4200);
        check(!meter.reserve() && meter.peak() == 4200 && meter.threshold() == 6000);
    }

    private static void reservePaper() {
        var meter = new DemandWatch();
        var paper = new DemandTape.Spool();
        long time = 0;
        // The gauge rounds 32001 / 64000 to 50%. A replay must still know
        // the actual alarm threshold has not been reached.
        for (int j : new int[]{32_001, 32_000, 32_000, 38_400, 38_400, 38_400, 38_400, 38_400, 38_400}) {
            paper.take(time += DemandTape.PERIOD, meter, j, 64_000);
            meter.sampleReserve(j, 64_000);
            var now = paper.cut();
            check(now.valid() && now.reserve() && now.replay().shed() == meter.shed());
        }
        var tape = paper.cut();
        var trial = new DemandTrial(tape);
        check(trial.goalJ() == 64_000 && trial.storedJ(0) == 32_001 && trial.demand(0) == 4000);
        check(!trial.output(1) && trial.output(2) && trial.output(7) && !trial.output(8));
        trial.mark(2);
        check(trial.threshold() == 2000 && !trial.output(2) && trial.original(2));
        trial.begin(0, 1000);
        trial.draw(2, 1000);
        check(trial.output(1) && !trial.original(1) && tape.loads().get(0) == 32_001);
        trial.reset();
        check(!trial.output(1) && trial.output(2) && tape.turn().goalJ() == 64_000);

        // Retain the initial contact across the cut, even if the only edge
        // lies outside the visible ten-second interval.
        for (int i = 0; i < DemandTape.LIMIT + 3; i++) {
            int j = i < 2 ? 20_000 : 36_000;
            paper.take(time += DemandTape.PERIOD, meter, j, 64_000);
            meter.sampleReserve(j, 64_000);
        }
        check(paper.cut().loads().size() == DemandTape.LIMIT && paper.cut().replay().shed());
        paper.take(time += DemandTape.PERIOD, meter, 80_000, 32_000);
        check(paper.cut().loads().size() == 1 && paper.cut().reading(0) == DemandWatch.MAX);
        paper.take(time + DemandTape.PERIOD, meter, 1000);
        check(!paper.cut().reserve() && paper.cut().entry() == 0);
        // A sixty-four cupboard hall is outside the old 17-cell ceiling.
        var bigWatch = new DemandWatch();
        var bigSpool = new DemandTape.Spool();
        for(int raw:new int[]{1_300_000, 1_024_001, 1_024_000, 1_024_000, 1_024_000}){
            bigSpool.take(time += DemandTape.PERIOD, bigWatch, raw, 2_048_000);
            bigWatch.sampleReserve(raw, 2_048_000);
        }
        check(bigSpool.cut().valid() && bigSpool.cut().loads().get(0)==1_300_000 && bigSpool.cut().loads().get(1)==1_024_001);
        check(bigSpool.cut().replay().shed() && bigWatch.shed());
        check(!new DemandTape(2, 0, 1, java.util.List.of(1), 1201).valid());
        check(!new DemandTape(2, 0, 1, java.util.List.of(DemandTape.MAX_J+1), 32_000).valid());
    }

    private static void demandWatch() {
        var meter = new DemandWatch();
        var frame = new DemandWatch();
        // A shared motor with an isolated inrush should leave a mark but
        // not drop the second shoulder of the fork.
        meter.sample(8000);
        meter.sample(4999);
        if (meter.shed() || meter.peak() != 8000 || meter.comparator() != 10)
            throw new AssertionError("start pulse");
        meter.clearPeak();
        if (meter.peak() != 4999) throw new AssertionError("cannot drag the witness through a live needle");
        meter.sample(6000);
        if (meter.shed()) throw new AssertionError("early");
        meter.sample(6000);
        for (int i=0; i<25; i++) meter.sample(5001);
        if (!meter.shed()) throw new AssertionError("deadband");
        for (int i=0; i<5; i++) meter.sample(5000);
        if (!meter.shed()) throw new AssertionError("early pickup");
        meter.sample(5000);
        if (meter.shed()) throw new AssertionError("late pickup");
        var dice = new java.util.Random(61527071);
        int strip = meter.strip();
        for (int i=0; i<4096; i++) {
            if (i % 9 == 0) meter.turn();
            int w = dice.nextInt(8001);
            meter.sample(w);
            strip = strip << 4 | (int) Math.ceil(15.0 * w / 8000);
            if (i % 47 == 0) meter.clearPeak();
            frame.receive(meter.face());
            if (frame.watts()!=w || frame.peak()!=meter.peak() || frame.strip()!=strip || frame.threshold()!=meter.threshold())
                throw new AssertionError("meter sync");
        }
        meter.sample(8000);
        meter.sample(8000);
        if (!meter.shed()) throw new AssertionError("rated load");
        meter.sample(-1);
        if (meter.shed() || meter.watts()!=0 || meter.strip()!=0 || meter.peak()!=8000)
            throw new AssertionError("remove cable");
        meter.restore(4,5001,false);
        if (meter.watts()!=0 || meter.threshold()!=8000 || meter.peak()!=5001) throw new AssertionError("reload watch");
    }

    private static void demandBench() {
        var paper = new DemandTape(3, 1, 3, java.util.List.of(6000, 5000, 5000, 5000, 5000, 5000, 0, 0));
        var trial = new DemandTrial(paper);
        check(trial.onSite() && trial.period() == 80 && trial.beat(1.0) == 7);
        check(!trial.tripped(0) && !trial.tripped(.1249) && trial.tripped(.125) && !trial.tripped(.875));
        trial.mark(4);
        check(trial.original(0) && !trial.output(0));
        trial.begin(0, 0);
        trial.draw(6, 6000);
        trial.draw(7, 8000);
        for (int i=0; i<7; i++) check(trial.demand(i) == 1000*i);
        trial.begin(7, 7000);
        trial.draw(-1, 0);
        for (int i=0; i<8; i++) check(trial.demand(i) == 1000*i);
        check(trial.sketch() && trial.original(0) && trial.previous(7) == 0);
        trial.reset();
        check(!trial.sketch() && trial.mark() == 3 && trial.output(0));
        for (int f=0; f<3; f++) {
            trial.next();
            for (int mark=1; mark<=4; mark++) {
                trial.mark(mark);
                var checkMeter = new DemandWatch();
                checkMeter.restore(mark, 0, false);
                for (int i=0; i<trial.size(); i++) {
                    checkMeter.sample(trial.demand(i));
                    if (!trial.onSite()) check(checkMeter.shed() == trial.output(i));
                    check(trial.tripped((i+1)/(double)trial.size()) == trial.output(i));
                }
            }
        }
        check(trial.onSite() && trial.demand(0) == 6000);
        var instant = new DemandTrial(new DemandTape(2, 0, 2, java.util.List.of(3158)));
        instant.begin(3, 9900);
        instant.draw(-10, -415);
        check(instant.size() == 1 && instant.demand(0) == 0 && instant.previous(0) == 3158);
    }

    private static void demandTape() {
        var reels = new DemandTape.Spool();
        var dial = new DemandWatch();
        var jitter = new java.util.Random(83167);
        boolean[] contacts = new boolean[DemandTape.LIMIT];
        int[] loads = new int[DemandTape.LIMIT];
        int count = 0;
        for (int i = 0; i < 8000; i++) {
            long tick = (long)i * DemandTape.PERIOD;
            if (i % 79 == 0) {
                dial.turn();
                count = 0;
            }
            int sample = i % 87 == 0 ? -1 : jitter.nextInt(DemandWatch.MAX + 1);
            reels.take(tick, dial, sample);
            dial.sample(sample);
            if (sample < 0) {
                count = 0;
                check(!reels.available(tick));
                continue;
            }
            count = Math.min(count + 1, loads.length);
            contacts[i % loads.length] = dial.shed();
            loads[i % loads.length] = sample;
            check(reels.available(tick));
            check(reels.available(tick + DemandTape.PERIOD));
            check(!reels.available(tick + DemandTape.PERIOD + 1));
            var strip = reels.cut();
            check(strip.valid() && strip.loads().size() == count && strip.source() == dial.notch());
            var copy = strip.start(strip.pin());
            for (int j=0; j<count; j++) {
                int index = (i + 1 + j - count) % loads.length;
                int w = strip.loads().get(j);
                check(loads[index] == w);
                copy.sample(w);
                check(copy.shed() == contacts[index]);
            }
            copy = strip.replay();
            int next = jitter.nextInt(DemandWatch.MAX + 1);
            var direct = strip.start(strip.pin());
            for (int w : strip.loads()) direct.sample(w);
            direct.setNotch(strip.pin());
            direct.sample(next);
            copy.sample(next);
            check(copy.shed() == direct.shed());
            check(strip.turn().turn().turn().turn().equals(strip));
        }

        // A strip beginning on the sixth return beat drops the relay
        // immediately. Tuning another pin starts a full return instead.
        var returning = new DemandTape(3, 7, 3, java.util.List.of(0));
        check(!returning.replay().shed() && returning.turn().replay().shed());
        var rising = new DemandTape(3, 1, 3, java.util.List.of(8000));
        check(rising.replay().shed() && !rising.turn().replay().shed());
        check(!new DemandTape(1, 8, 1, java.util.List.of(0)).valid());
        check(!new DemandTape(1, 0, 5, java.util.List.of(0)).valid());
        check(!new DemandTape(2, 0, 1, java.util.List.of(8001)).valid());
        check(!new DemandTape(1, 0, 1, java.util.List.of()).valid());
        check(!new DemandTape(1, 0, 1, java.util.Collections.nCopies(21, 8000)).valid());
        reels.take(42, dial, 1000);
        reels.take(42 + 2*DemandTape.PERIOD, dial, 4202);
        check(reels.cut().loads().equals(java.util.List.of(4202)));
    }

    private static void thermalSand() {
        int grains = 0, saved = 0, boiled = 0;
        for (int step = 0; step < 125; ++step) {
            int capture = ThermalSand.exchange(grains, 384, 0, false);
            if (capture != 80) throw new AssertionError("charge cap");
            grains = ThermalSand.after(grains, capture);
        }
        if (grains != ThermalSand.CAPACITY || ThermalSand.energyJ(grains) != 256000
                || ThermalSand.analog(grains) != 15 || ThermalSand.exchange(grains, 10, 0, true) != 0)
            throw new AssertionError("full heat bank");
        for (int step = 0; step < 125; ++step) {
            if (ThermalSand.exchange(grains,0,100,false) != 0) throw new AssertionError("reserve lock");
            int heat = ThermalSand.exchange(grains,0,250,true);
            if (heat != -64) throw new AssertionError("discharge rate");
            grains = ThermalSand.after(grains, heat);
        }
        if (grains != 0 || ThermalSand.analog(grains) != 0) throw new AssertionError("cold");
        // A changing demand and partial shadows can leave any residue modulo five.
        var random = new java.util.Random(2571);
        for (int i = 0; i < 20_000; ++i) {
            int exposure = random.nextInt(385), room = random.nextInt(251);
            int net = exposure - room;
            for (int n = 0; n < 4; ++n) {
                int move = ThermalSand.exchange(grains, net, -net, true);
                if (Math.abs(move) > Math.abs(net)) throw new AssertionError("double claim");
                grains = ThermalSand.after(grains, move);
                saved += Math.max(0, move);
                boiled += Math.max(0, -move);
                net -= move;
                if (grains < 0 || grains > ThermalSand.CAPACITY || 4*saved != grains + 5*boiled)
                    throw new AssertionError("unearned steam");
            }
        }
    }

    private static void mirrorField() {
        int[] reach = {0, 8, 20, 36, 48};
        for (int h = 1; h <= SolarArc.HEIGHT; h++) {
            long map = 0;
            for (int ray = 0; ray < 8; ray++) for (int d = 1; d <= 9; d++) {
                boolean enabled = SolarArc.inFocus(h, ray, d);
                int radius = d * d * (1 + (ray & 1));
                if (enabled != (radius > 1 && radius <= 4*h*h)) throw new AssertionError("spoke reach");
                if (!enabled) continue;
                long bit = SolarArc.bit(ray, d);
                if (Long.bitCount(bit) != 1 || (map & bit) != 0) throw new AssertionError("duplicate mirror");
                map |= bit;
                for (int i = 1; i <= d; i++) {
                    int lo = Math.max(0, SolarArc.low(h,d,i)), hi = SolarArc.high(h,d,i);
                    if (lo > hi || hi > h || i == d && lo != 0) throw new AssertionError("optical crossing");
                    for (int p = -49; p <= 49; p++) {
                        double sample = .625 + h * (d - i + p / 100d) / d;
                        if (sample >= 0 && (sample < lo || sample >= hi + 1)) throw new AssertionError("ray missed a cell");
                    }
                }
            }
            if (Long.bitCount(map) != reach[h] || SolarArc.sites(h) != reach[h]) throw new AssertionError("seat count");
            if (h == 4 && map != (1L << 48) - 1) throw new AssertionError("layout holes");
            for (int light = 0; light <= 8; light++) {
                for (int j = 0; j <= 32000; j += 17) {
                    int made = SolarArc.feedMb(h, reach[h], light, j, 4000);
                    if (made < 0 || made * 32 > 8000 || made > reach[h] * light
                            || made * 32 > Math.max(0, h * 8000 - j)) throw new AssertionError("steam overfill");
                    if (SolarArc.feedMb(h, reach[h], light, j, 1) != Math.min(1, made))
                        throw new AssertionError("last drop");
                }
            }
        }
        if (SolarArc.sunlight(0,0,0) != 8 || SolarArc.sunlight(180,0,0) != 0
                || SolarArc.sunlight(0,1,0) != 2 || SolarArc.sunlight(0,1,1) != 0
                || SolarArc.feedMb(1,8,8,0,4000) != 64 || SolarArc.feedMb(1,8,8,7970,4000) != 0
                || SolarArc.feedMb(4,48,8,24000,4000) != 250)
            throw new AssertionError("solar nameplate");
    }

    private static void yardLight() {
        for (int joules = -1; joules <= 100; joules++) {
            int shutters = YardBeam.stage(joules);
            if (shutters < 0 || shutters > 4 || (shutters == 4) != (joules >= 80))
                throw new AssertionError("relay fired outside its budget: " + joules);
            if (YardBeam.brightness(shutters) != (joules < 20 ? 0 : joules < 40 ? 8 : joules < 60 ? 12 : 15))
                throw new AssertionError("lamp brightness: " + joules);
        }
        for (boolean night : new boolean[]{false, true}) {
            for (boolean contact : new boolean[]{false, true}) {
                if (YardBeam.switched(0, night, contact) != (night && !contact)
                        || YardBeam.switched(1, night, contact) == contact
                        || YardBeam.switched(2, night, contact) != contact)
                    throw new AssertionError("lamp contacts");
            }
        }
        if (YardBeam.demand(false) != 60 || YardBeam.demand(true) != 80)
            throw new AssertionError("isolated pilot beam must draw no power");
    }

    private static void thermalStrip() {
        for (int notch = 0; notch <= ThermalStrip.LAST; notch++) {
            int held = 0;
            for (int tick = 0; tick < 10_000; tick += 10) {
                held = ThermalStrip.paid(ThermalStrip.heat(held, tick - 10L, tick, notch),
                        ThermalStrip.limitW(notch) / 2);
                if (ThermalStrip.bands(held) != 0 || ThermalStrip.latched(held, false, true, false))
                    throw new AssertionError("rated current heated the contacts");
            }
        }
        int held = 0;
        for (int tick = 0; tick <= 30; tick += 10) {
            held = ThermalStrip.paid(ThermalStrip.heat(held, tick - 10L, tick, 1), 4_000);
            if (ThermalStrip.latched(held, false, true, false) != (tick == 30))
                throw new AssertionError("wrong inrush response");
        }
        if (held != 12_000 || ThermalStrip.bands(held) != 4 || ThermalStrip.untilReset(held, 1) != 80
                || !ThermalStrip.latched(ThermalStrip.heat(held, 30, 109, 1), true, true, true)
                || ThermalStrip.heat(held, 30, Long.MAX_VALUE, 1) != 0)
            throw new AssertionError("residual heat or reset margin lost");
        int cool = ThermalStrip.heat(held, 30, 110, 1);
        if (cool != 4_000 || ThermalStrip.bands(cool) != 0 || !ThermalStrip.latched(cool, true, false, false)
                || ThermalStrip.latched(cool, true, false, true) || ThermalStrip.latched(cool, true, true, false))
            throw new AssertionError("incorrect manual / automatic reset");
    }

    private static void twinWinding() {
        check(SpanLoss.combinedW(64) == 15_200);
        check(SpanLoss.request(1, 65, 0, true) == 0 && SpanLoss.request(1, 33, 0, false) == 0);
        // Vary the load between a relay's pilot current and a whole motor burst.
        long paid;
        long delivered;
        for (int run = 2; run <= SpanLoss.BOOST_MAX; run++) {
            int carry = 0;
            paid = delivered = 0;
            for (int i = 0; i < 4_000; i++) {
                int wanted = (i * 7919 + run * 37) % 4_000 + 1;
                int bid = SpanLoss.request(wanted, run, carry, true);
                check(bid > 0 && bid <= PowerWindow.LINE_J);
                int net = SpanLoss.output(bid, run, carry, true);
                check(net <= wanted && (net == wanted || bid == PowerWindow.LINE_J));
                check(SpanLoss.output(bid - 1, run, carry, true) < wanted);
                carry = SpanLoss.remainder(bid, run, carry, true);
                paid += bid;
                delivered += net;
                check(carry >= 0 && carry < 1_600);
                check((paid - delivered) * 1_600 + carry == paid * (run + 16));
            }
        }
    }

    private static void rollingOnOneBelt() {
        for (int index = 0; index < 2; index++) {
            boolean fast = index == 1;
            int step = fast ? 4 : 8;
            check(RollPass.cribTicks(fast) == step * 3);
            check(RollPass.cribOutput(fast) == (fast ? 100 : 50));
            check(RollPass.ticks(fast) == step * 2);
            check(RollPass.ratedW(fast) == (fast ? 3000 : 2000));
            check(RollPass.meanW(fast) == (fast ? 2500 : 1250));
            int credit = 0;
            for (int t = 0; t <= 3 * step; t++) {
                if (t == step || t == 2 * step) credit += RollPass.request(credit);
                check(credit == RollPass.indexedJ((double) t / (3 * step)));
            }
            check(credit == RollPass.WORK_J && RollPass.request(credit) == 0);
        }
    }

    private static void bankFeeders() {
        for (int layout : new int[] {0, 0x10, 0x110, 0x230, 0x31, 0x4a14, 0x7eb, 0xffff}) {
            for (int col = -1; col < 4; col++) for (int load : new int[] {2000, Electrical.DISCHARGE_W}) {
                var run = new CapacitorRun(layout, col, load);
                int j = 0;
                for (int t = -run.fillSeconds * 2; t <= 2 * (run.seconds - run.fillSeconds); t++) {
                    int accounted = run.boxJ(t) + run.heldJ(t);
                    for (int i = 0; i < 16; i++) {
                        int cell = run.bankJ(i, t);
                        check(cell >= 0 && cell <= Electrical.ACCUMULATOR_J && cell % Electrical.STORAGE_STEP_J == 0);
                        check(cell == 0 || (layout & 1 << i) != 0);
                        accounted += cell;
                    }
                    check(accounted == j && run.storedJ(t) == j);
                    if (t < 0) j += Electrical.CHARGE_W / 2;
                    else if (j > 0) j -= run.feeding(t) ? load : load / 2;
                }
                check(j == 0);
            }
        }
        var split = new CapacitorRun(0x230, 1, Electrical.DISCHARGE_W);
        check(split.dualSeconds == 6 && split.seconds == 42);
        check(split.bankJ(5, 1) == 28_000 && split.bankJ(9, 1) == 28_000);
        check(split.boxJ(12) == 32_000 && !split.feeding(12));
        check(new CapacitorRun(0x210, 1, 2000).dualSeconds == 0);
    }

    public static void main(String[] args) {
        bankFeeders();
        rollingOnOneBelt();
        twinWinding();
        thermalStrip();
        yardLight();
        mirrorField();
        feederTrial();
        afterglow();
        moonBench();
        sundial();
        optics();
        thermalSand();
        demandWatch();
        reserveRelay();
        reservePaper();
        demandTape();
        demandBench();
        check(Electrical.CABLE_W == 8_000 && Electrical.VOLTAGE * Electrical.CABLE_A == Electrical.CABLE_W);
        check(PowerWindow.LINE_J == 4_000 && PowerWindow.TICKS == 10);
        check(Electrical.workshopWatts(false) == 2_000 && Electrical.workshopWatts(true) == 4_000);
        check(Electrical.STEAM_BATCH_J / (double) Electrical.STEAM_W == 4.0);
        check(Electrical.PUMP_J_PER_MB * 250 == 1_000);
        check(EngineeringUnits.power(1_250).equals("1.25 kW"));
        check(EngineeringUnits.energy(31_500).equals("31.5 kJ"));
        check(EngineeringUnits.energy(4_500,24_000).equals("4.5 / 24 kJ"));
        check(EngineeringUnits.power(350,2_000).equals("0.35 / 2 kW"));
        check(EngineeringUnits.energy(1,1_000_000).equals("1 J / 1 MJ"));
        check(EngineeringUnits.energy(999_999,1_000_000).equals("0.999 / 1 MJ"));
        check(EngineeringUnits.energy(java.math.BigInteger.valueOf(341_500)).equals("341.5 kJ"));
        check(EngineeringUnits.energy(java.math.BigInteger.TEN.pow(60)).equals("1e60 J"));
        check(EngineeringUnits.clock(java.math.BigInteger.valueOf(20)).equals("00:20"));
        check(EngineeringUnits.clock(java.math.BigInteger.valueOf(3610)).equals("01:00:10"));
        check(EngineeringUnits.volume(250).equals("250 mB"));
        check(EngineeringUnits.flow(1250).equals("1.25 B/s"));
        steadyBank();
        changingDemand();
        parallelFeed();
        mixedDrive();
        movingBoundary();
        governor();
        flywheel();
        transferContacts();
        overhead();
        counterweight();
    }

    private static void flywheel() {
        check(FlywheelRule.CAPACITY_J == 5_000 && FlywheelRule.INPUT_J == 1_000);
        check(FlywheelRule.START_J == PowerWindow.LINE_J && FlywheelRule.START_J == 4_000);
        for (int held = 0, last = -1; held <= FlywheelRule.CAPACITY_J; held++) {
            int draw = FlywheelRule.request(held);
            int signal = FlywheelRule.signal(FlywheelRule.detent(held));
            check(held + draw <= FlywheelRule.CAPACITY_J && draw <= 1_000);
            check(signal >= last && (signal == 15) == (draw == 0));
            last = signal;
        }
        for (int paid : new int[]{1, 175, 500, 999, 1_000}) {
            int held = 0, rounds = 0;
            while (held < FlywheelRule.CAPACITY_J) {
                held += Math.min(FlywheelRule.request(held), paid);
                check(++rounds <= 5_000);
            }
            check(rounds == Math.ceilDiv(FlywheelRule.CAPACITY_J, paid));
            check(held - FlywheelRule.START_J == 1_000);
        }
        var sparse = new FlywheelRule.Spin();
        var dense = new FlywheelRule.Spin();
        for (int tick = 0; tick <= 70; tick++) {
            int position = tick >= 60 ? 0 : tick / 10;
            if (tick % 10 == 0) check(sparse.angle(tick, 0, position) == dense.angle(tick, 0, position));
            for (int i = 1; i < 5; ++i) {
                float phase = dense.angle(tick, i * .2f, position);
                check(phase >= 0 && phase <= 1);
            }
        }
        check(sparse.angle(71, .5f, 0) == sparse.angle(999_999, 0, 0));
        check(sparse.angle(0, 0, 0) == 0);
        var held = new FlywheelRule.Spin();
        float saved = held.angle(40, 0, 2);
        check(held.angle(250, 0, 2) == saved && !held.winding(250));
        check(held.angle(251, 0, 3) == saved && held.winding(251));
        check(held.angle(261, 0, 3) != saved && !held.winding(261));
        check(held.angle(266, 0, 3) == held.angle(10_000, .75f, 3));
    }

    private static void transferContacts() {
        var meter = new TransferContacts();
        check(meter.read(700) == 0);
        meter.deliver(700, false, 250);
        meter.deliver(700, true, 750);
        meter.deliver(703, false, 1000);
        int sample = meter.read(709);
        check(TransferContacts.watts(sample, false) == 2500);
        check(TransferContacts.watts(sample, true) == 1500);
        check(TransferContacts.signal(TransferContacts.mask(sample), false) == 15);
        sample = meter.read(710);
        check(TransferContacts.watts(sample, false) == 2000 && TransferContacts.watts(sample, true) == 0);
        check(TransferContacts.signal(TransferContacts.mask(sample), true) == 10);
        check(meter.settled(710) == 3);
        meter.deliver(710, true, 3000);
        check(meter.settled(710) == 3 && meter.settled(711) == 3);
        check(meter.settled(713) == 3 && meter.settled(714) == 2);
        check(TransferContacts.signal(TransferContacts.mask(meter.read(713)), true) == 5);
        check(meter.read(720) == 0);
        meter.deliver(999, true, 4000);
        check(TransferContacts.watts(meter.read(999), true) == Electrical.CABLE_W);
        meter.deliver(100, false, 4000);
        check(meter.read(100) == 4000);
        var blade = new TransferContacts.Blade();
        check(blade.sample(9, 0, false) == 0);
        check(blade.sample(10, 0, true) == 0 && blade.sample(11, 0, true) == .5f);
        check(blade.sample(12, 0, true) == 1 && blade.sample(13, 0, false) == 1);
        check(blade.sample(15, 0, false) == .5f && blade.sample(17, 0, false) == 0);
    }

    private static void counterweight() {
        var top = new GravityRule.Stack(8, 0);
        int weight = 0, paid = 0;
        while (top.request(weight) > 0) {
            int take = Math.min((paid % 131) + 1, top.request(weight));
            paid += take;
            weight = top.raised(weight, take);
        }
        check(paid == 80000 && top.available(weight) == 64000 && top.signal(weight) == 15);
        for (int floor = 1; floor <= GravityRule.LEVELS; floor++) {
            var tower = new GravityRule.Stack(floor, 0);
            int stored = tower.capacity() * 5;
            int picture = tower.display(stored);
            check(GravityRule.blocks(picture) == floor && GravityRule.height(picture) == floor);
            var missing = new GravityRule.Stack(floor - 1, 0);
            check(missing.braked(stored) && missing.request(stored) == 0 && missing.available(stored) == 0);
            check(missing.signal(stored) == 0 && GravityRule.braked(missing.display(stored)));
            check(missing.raised(stored, 0) == stored && missing.lowered(stored, 0) == stored);
            for (int catchAt = 0; catchAt <= floor; catchAt++) {
                var brake = new GravityRule.Stack(floor, catchAt);
                check(GravityRule.latch(brake.display(stored)) == catchAt);
                int rest = brake.lowered(stored, brake.available(stored));
                check(rest == 40000 * catchAt && brake.signal(rest) == 0 && brake.available(rest) == 0);
                check(tower.available(rest) == 8000 * catchAt);
                for (var phase : GravityRule.Phase.values()) {
                    int code = phase.encode(brake);
                    check(GravityRule.Phase.decode(code) == phase && (code & 15) == floor && (code >> 4 & 15) == catchAt);
                }
            }
        }
        // Alternating tiny top-ups and drains must never manufacture a joule.
        int in = 0, out = 0;
        weight = 0;
        for (int i = 0; i < 10000; i++) {
            int add = Math.min(i % 37, top.request(weight));
            weight = top.raised(weight, add);
            int sent = Math.min(i % 19, top.available(weight));
            weight = top.lowered(weight, sent);
            in += add;
            out += sent;
            check(weight >= 0 && weight <= GravityRule.MAX_WEIGHT && out * 5 + weight <= in * 4);
        }
    }

    private static void overhead() {
        check(SpanLoss.request(1, 1, 0) == 0 && SpanLoss.request(1, 33, 0) == 0);
        check(SpanLoss.ceilingW(20) == 7600 && SpanLoss.output(4000, 32, 0) == 3680);
        for (int d = SpanLoss.MIN; d <= SpanLoss.MAX; d++) {
            int debt = 0, sent = 0, received = 0;
            for (int i = 1; i <= 1600; i++) {
                int need = (i * 157) % 4000 + 1;
                int bid = SpanLoss.request(need, d, debt);
                int got = SpanLoss.output(bid, d, debt);
                check(got <= need && (got == need || bid == 4000));
                check(SpanLoss.output(bid - 1, d, debt) < need);
                int paid = Math.min(bid, i % 503 + 1);
                sent += paid;
                received += SpanLoss.output(paid, d, debt);
                debt = SpanLoss.remainder(paid, d, debt);
                check((sent - received) * SpanLoss.SCALE + debt == sent * d);
            }
            check(SpanLoss.height(true, d, .5f) - SpanLoss.height(false, d, 0) > 1);
        }
    }

    private static void governor() {
        // A protected tap is *not* an energy store, nor a reservation for its full rated ceiling.
        check(FeederShare.limitJ(1) == 500 && FeederShare.limitJ(8) == 4000);
        check(FeederShare.setting(1, true) == 8 && FeederShare.setting(8, false) == 1);
        for (int kw = 1; kw <= 8; kw++) {
            for (int watts = 0; watts <= 8000; watts++) {
                int load = FeederShare.load(watts, kw);
                check(load == Math.min(4, (int) Math.ceil(watts / (250.0 * kw))));
                check(FeederShare.signal(load) == Math.min(load * 4, 15));
            }
        }
        var branch = new PowerWindow();
        branch.record(0, 10, 1000, 1000, 1000, 0);
        branch.record(0, 20, 1000, 1000, 500, 0);
        branch.record(0, 30, 2000, 2000, 0, -1);
        check(branch.branchJ(0, 20, 1000, 4000) == 2000);
        check(branch.branchJ(1, 20, 1000, 1500) == 1500);
        check(branch.branchJ(10, 10, 250, 2000) == 1250);
        check(branch.branchJ(11, 10, 250, 2000) == 250);

        // A fifth 2 kW machine turns up after four peers already spent this window.
        // It receives its full share at the next boundary, even if it is visited last.
        var trunk = new PowerWindow();
        for (int tick = 0; tick <= 90; tick += 10) {
            for (int i = 0; i < 5; i++) {
                int priority = i == 4 ? FeederShare.PROTECTED : 0;
                int value = trunk.available(tick, i, 1000, 4000, priority);
                check(value == (i == 4 ? (tick == 0 ? 0 : 1000) : (tick == 0 ? 1000 : 750)));
                trunk.record(tick, i, 1000, 1000, value, priority);
            }
            check(trunk.actualJ(tick) == 4000);
        }
        check(!trunk.acceptsBurst(99) && !trunk.acceptsBurst(100) && trunk.acceptsBurst(101));
        check(trunk.available(101, 5, 4000, 4000, 0) == 4000);
    }

    private static void steadyBank() {
        int[] work = new int[3];
        var line = new PowerWindow();
        for (int tick = 10; tick <= 1200; tick += 10) {
            for (int owner = 0; owner < 3; owner++) {
                int given = line.available(tick, owner, 1000, 4000, 0);
                check(given == 1_000);
                line.record(tick, owner, 1000, 1000, given, 0);
                work[owner] += given;
            }
            check(line.actualJ(tick) == 3_000 && line.requestedJ(tick) == 3_000);
        }
        check(Arrays.stream(work).sum() == 360_000);
        check(12 * Electrical.STEAM_BATCH_J - Arrays.stream(work).sum() == 24_000);
        check(line.actualJ(1209) == 3_000 && line.actualJ(1210) == 0);
    }

    private static void changingDemand() {
        int[] stored = new int[5];
        int[] out = new int[5];
        var line = new PowerWindow();
        int delivered = 0;
        for (int t = 10; t <= 400; t += 10) {
            for (int owner = 0; owner < stored.length; owner++) {
                int request = Math.min(1_000, 4_000 - stored[owner]);
                int room = line.available(t, owner, 1000, 4000, 0);
                int amount = Math.min(room, request);
                if (t >= 20) check(room == 800);
                line.record(t, owner, 1000, request, amount, 0);
                delivered += amount;
                stored[owner] += amount;
                if (stored[owner] == 4_000) {
                    out[owner]++;
                    stored[owner] = 0;
                }
            }
            check(line.actualJ(t) <= 4_000);
        }
        check(delivered == Arrays.stream(out).sum() * 4_000 + Arrays.stream(stored).sum());
        check(Arrays.stream(out).min().orElseThrow() >= 7);
        check(line.available(421, 6, 2000, 4000, 0) == 2_000);
    }

    private static void parallelFeed() {
        var a = new PowerWindow();
        var b = new PowerWindow();
        var motor = new PowerWindow();
        java.util.Map<Long, PowerWindow> grid = java.util.Map.of(1L, a, 2L, b, 3L, motor);
        a.record(16, 3, 4_000, 4_000, 1_500, 0);
        b.record(16, 3, 4_000, 4_000, 2_500, 0);
        motor.record(16, 3, 4_000, 4_000, 4_000, 0);
        var one = new PowerWindow.Station(16, grid::get);
        one.include(1);
        check(one.actualJ() == 1_500 && one.requestedJ() == 1_500);
        one.include(2);
        check(one.actualJ() == 4_000 && one.requestedJ() == 4_000);

        a.record(17, 4, 2_000, 2_000, 1_000, -1);
        b.record(17, 4, 2_000, 2_000, 0, -1);
        var two = new PowerWindow.Station(17, grid::get);
        two.include(1);
        two.include(2);
        check(two.actualJ() == 5_000 && two.requestedJ() == 6_000);
        var cutoff = new PowerWindow.Station(26, grid::get);
        cutoff.include(1);
        cutoff.include(2);
        check(cutoff.actualJ() == 1_000 && cutoff.requestedJ() == 2_000);
    }

    private static void mixedDrive() {
        var line = new PowerWindow();
        line.record(10, 1, 2_000, 2_000, 2_000, 0);
        line.record(10, 2, 1_000, 1_000, 1_000, 0);
        line.record(10, 3, 2_000, 2_000, 1_000, -1);
        check(line.available(20, 3, 2_000, 4_000, -1) == 1_000);
        check(line.available(20, 1, 2_000, 4_000, 0) == 2_000);
        line.record(20, 4, 2_000, 2_000, 2_000, 1);
        check(line.available(20, 3, 2_000, 4_000, -1) == 0);
        check(line.available(20, 1, 2_000, 4_000, 0) == 1_334);
        check(line.available(20, 2, 1_000, 4_000, 0) == 667);
    }

    private static void movingBoundary() {
        int[] ring = new int[10];
        var line = new PowerWindow();
        var random = new Random(94);
        for (int tick = 1; tick < 5000; tick++) {
            ring[tick % 10] = 0;
            int clients = random.nextInt(9);
            for (int i = 0; i < clients; i++) {
                int owner = random.nextInt(27);
                int nominal = random.nextInt(4000) + 1;
                int room = line.available(tick, owner, nominal, 4_000, 0);
                int request = random.nextInt(nominal) + 1;
                int paid = Math.min(request, room);
                check(room >= 0 && room <= nominal);
                line.record(tick, owner, nominal, request, paid, 0);
                ring[tick % 10] += paid;
                check(line.actualJ(tick) == Arrays.stream(ring).sum());
                check(line.actualJ(tick) <= 4_000);
            }
        }
    }

    private static void check(boolean success) {
        if (!success) throw new AssertionError();
    }
}
