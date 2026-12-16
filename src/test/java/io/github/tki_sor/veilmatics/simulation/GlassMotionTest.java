package io.github.tki_sor.veilmatics.simulation;

import java.util.Random;

/// The same bytes that are delivered by vanilla block events drive a six-arm
/// visual state. No Minecraft classes, pretend inventories or renderer needed.
public final class GlassMotionTest {
    private GlassMotionTest() {}

    private static void expect(boolean ok) {
        if (!ok) throw new AssertionError("unexpected glass motion");
    }

    public static void run() {
        int[] floors = {1,32,64,125,250,500,750,1_000};
        for (int v = 1, band = 0; v <= 16_000; v++) {
            while (band < floors.length - 1 && v >= floors[band + 1]) band++;
            expect(GlassDose.band(v) == band);
            for (int face = 0; face < 6; face++)
                expect(GlassDose.grade(GlassDose.outlet(face,v),face) == band);
        }
        int runs = 0;
        var random = new Random(0x9a51);
        for (int source = 0; source <= 6; source++) {
            for (int branches = 1; branches <= 63; branches++) {
                if ((branches & 1 << source) != 0) continue;
                for (int rep = 0; rep < 144; rep++) {
                    int[] doses = new int[7];
                    int packed = 0;
                    for (int j = 0; j < 6; j++) {
                        if ((branches & 1 << j) == 0) continue;
                        int v = 1 + random.nextInt(1_000);
                        doses[j] = v;
                        doses[source] += v;
                        packed |= GlassDose.outlet(j, v);
                    }
                    boolean hot = rep % 3 == 2, reverse = (rep & 1) != 0;
                    int first = source, covered = 0, count = 0;
                    var motion = new GlassMotion();
                    while ((packed & 63) != 0) {
                        int next = GlassDose.group(packed, first, rep % 72, doses[source]);
                        int ports = (next & 63) | (hot ? 64 : 0) | (reverse ? 128 : 0);
                        int flow = next >>> 6;
                        expect(flow <= 255 && GlassDose.valid(ports,flow));
                        int connected = (ports & 63) | (first == 6 ? 0 : 1 << first);
                        expect(connected != 0 && (connected & covered) == 0);
                        expect(GlassDose.delay(flow,reverse) ==
                                (reverse ? 3 - Math.min(3,rep%72) : Math.min(3,rep%72)));
                        for (int j = 0; j < 6; j++) {
                            if ((connected & 1 << j) != 0) expect(flow >>> 5 == GlassDose.band(doses[j]));
                        }
                        covered |= connected;
                        expect(++count <= 6);
                        motion.accept(71,ports,flow);
                        packed &= ~(ports & 63);
                        first = 6;
                    }
                    int expected = GlassTransit.route(source, branches, reverse);
                    expect(covered == GlassTransit.arms(expected));
                    if (Integer.bitCount(branches) == 1) expect(count == 1);
                    var sample = new GlassMotion.Snapshot();
                    motion.sample(78, .5f, 63, sample);
                    expect(sample.route() == expected && sample.covers(covered));
                    for (int j = 0; j < 6; j++) {
                        boolean present = (covered & 1 << j) != 0;
                        expect(sample.width(j) == (present ? 31 : 0));
                        expect(sample.rate(j) == (present ? 1 + GlassDose.band(doses[j])/2 : 0));
                        expect(sample.brake(j) == 0);
                        boolean receives = (expected & (64 << j)) != 0;
                        expect((motion.delivery(78,j) > 0) == receives);
                        expect(motion.deliveryBand(78,j) == (receives ? GlassDose.band(doses[j]) : -1));
                        expect(motion.deliveryBand(88,j) == -1);
                    }
                    motion.sample(200, 0, 63, sample);
                    expect(!motion.alive(200) && sample.arms() == 0 && sample.rates() == 0);
                    runs++;
                }
            }
        }
        expect(!GlassDose.valid(64,6) && !GlassDose.valid(255,7));
        expect(GlassDose.speed(GlassDose.band(500),40) == GlassDose.speed(GlassDose.band(1_000),80));
        rateChanges();
        independentStrokes();
        observedCadence();
        disconnected();
        System.out.println("Sight-glass dispatch: " + runs + " rooted routes and six independent leases");
    }

    private static void rateChanges() {
        int changes = 0;
        var random = new Random(0x96a42);
        for (boolean hot : new boolean[]{false,true}) {
            for (int first = 1; first <= 4; first++) for (int last = 1; last <= 4; last++)
                for (int brake = 0; brake <= 7; brake++) for (int offset = 0; offset < 256; offset++) {
                    long tick = random.nextLong();
                    int next = GlassFilm.handoff(tick, offset, first, last, brake, hot);
                    for (int parity = 0; parity < 2; parity++) {
                        float a = GlassFilm.phase(tick,0,parity,first,brake,hot,offset);
                        float b = GlassFilm.phase(tick,0,parity,last,0,hot,next);
                        float d = Math.abs(a - b);
                        expect(Math.min(d, 2 - d) < 1f / 256 + 1e-6f);
                        changes++;
                    }
                }
            // Regardless of depth, the two sides of a seam keep their shared
            // bias after thousands of changes, including nearly dry restarts.
            var a = new GlassMotion();
            var b = new GlassMotion();
            var left = new GlassMotion.Snapshot();
            var right = new GlassMotion.Snapshot();
            long t = 3_000_000_000L;
            for (int j = 0; j < 20_000; j++) {
                t += 5 + random.nextInt(11);
                int dose = random.nextInt(8);
                int v = 32 | (hot ? 64 : 0) | (j % 210 < 105 ? 128 : 0);
                a.accept(t, v, GlassDose.flow(4, j % 5, dose));
                b.accept(t, v, GlassDose.flow(4, j % 5 + 1, dose));
                a.sample(t+4,0,63,left);
                b.sample(t+4,0,63,right);
                expect(left.rate(5) > 0 && left.rate(5) == right.rate(4));
                expect(left.offset(5) == right.offset(4) && left.brake(5) == right.brake(4));
            }
        }
        System.out.println(changes + " speed changes within 1/16 texel; 40000 adjacent arm updates without drift");
    }

    private static void observedCadence() {
        int half = GlassDose.flow(6, 0, GlassDose.band(HeadDrop.STROKE_MB));
        int bucket = GlassDose.flow(6, 0, GlassDose.band(ProcessWater.PUMP_MB));
        var s = new GlassMotion.Snapshot();
        var visible = new GlassMotion();
        var hidden = new GlassMotion();
        for (var pipe : new GlassMotion[]{visible, hidden}) {
            pipe.accept(0, 4, half);
            pipe.accept(0, 8, bucket);
            if (pipe == visible) pipe.sample(65, 0, 63, s);
            pipe.accept(66, 4, half);
            pipe.sample(72, 0, 63, s);
            expect(s.rate(2) == 3); // dry restart, even when the camera missed the stop
        }

        // A 10-tick runner and an 80-tick river pump share a junction.
        // Do not keep the runner spinning for a bucket's worth of time.
        var tee = new GlassMotion();
        tee.accept(0, 4, half);
        tee.accept(0, 8, bucket);
        tee.accept(HeadDrop.TICKS, 4, half);
        tee.sample(2 * HeadDrop.TICKS, 0, 63, s);
        expect(s.width(2) == 31 && s.rate(2) == 4);
        tee.sample(30, 0, 63, s);
        expect(s.width(2) > 0 && s.brake(2) > 0 && s.brake(3) == 0);
        tee.sample(40, 0, 63, s);
        expect(s.arms() == 8 && s.width(3) == 31);
        tee.accept(ProcessWater.PUMP_TICKS, 8, bucket);
        tee.sample(2 * ProcessWater.PUMP_TICKS - 1L, 0, 63, s);
        expect(s.width(3) == 31 && s.rate(3) == 2);
    }

    private static void disconnected() {
        int runs = 0;
        var snap = new GlassMotion.Snapshot();
        for (int inlet = 0; inlet < 6; inlet++) for (int mask = 1; mask <= 63; mask++) {
            if ((mask & 1 << inlet) != 0) continue;
            for (int reverse = 0; reverse < 2; reverse++) for (int cut = 0; cut <= 63; cut++) {
                var m = new GlassMotion();
                m.accept(1, mask | reverse << 7, GlassDose.flow(inlet, 0, 3));
                int before = GlassTransit.route(inlet, mask, reverse != 0);
                int remaining = (cut & (1 << inlet)) != 0 || (mask & ~cut) == 0
                        ? 0 : GlassTransit.route(inlet, mask & ~cut, reverse != 0);
                int removed = GlassTransit.arms(before) & ~GlassTransit.arms(remaining);
                expect(m.unplug(cut, 8) == removed);
                expect(m.unplug(cut, 8) == 0); // reorder per-neighbour block updates
                m.sample(9, 0, 63, snap);
                expect(snap.route() == remaining);
                for (int i = 0; i < 6; i++) {
                    boolean delivered = (remaining & (64 << i)) != 0;
                    expect((m.deliveryBand(9, i) == 3) == delivered);
                }
                runs++;
            }
        }
        System.out.println("Glass arm disconnection: " + runs + " branch selections, including all reversals");
    }

    private static void independentStrokes() {
        var s = new GlassMotion.Snapshot();
        var m = new GlassMotion();
        // East inlet; a 125 mB north leg and 750 mB south leg do not share their grade.
        m.accept(1, 4, GlassDose.flow(6, 0, 3));
        m.accept(1, 8, GlassDose.flow(5, 0, 6));
        m.sample(8, 0, 63, s);
        expect(s.rate(2) < s.rate(3));
        expect(m.delivery(8,2) > 0 && m.delivery(8,3) > 0 && m.delivery(8,5) == 0);
        m.accept(11, 8, GlassDose.flow(5, 0, 6));
        m.sample(12, 0, 63, s);
        expect(s.width(2) == 31 && s.width(3) == 31 && !s.covers(63));
        expect(m.delivery(14,2) == 0 && m.delivery(14,3) > 0);
        m.sample(24, .25f, 63, s);
        expect(s.width(2) < s.width(3) && s.brake(2) == 3 && s.brake(3) == 0);
        m.sample(29, 0, 63, s);
        expect(s.arms() == 40 && s.width(2) == 0 && s.rate(2) == 0);
        // Reverse only the south edge. Then send both directions at once:
        // this must not invent a direction on the contested leg.
        m.accept(32, 128 | 8, GlassDose.flow(6, 3, 5));
        m.sample(32, .5f, 63, s);
        expect((s.route() & 8) != 0 && (s.route() & (8 << 6)) == 0 && s.rate(3) != 0);
        m.accept(32, 8, GlassDose.flow(6, 0, 5));
        m.sample(32, .5f, 63, s);
        expect(GlassTransit.opposing(s.route()) == 8 && s.width(3) > 0 && s.rate(3) == 0);
        expect(s.rate(5) > 0 && m.delivery(32,3) == 0);
        m.sample(32, .5f, 32, s);
        expect(s.arms() == 32);
        m.sample(33, 0, 63, s);
        expect(s.arms() == 32); // reattaching without a new delivery never revives a pulse
        m.accept(3, 4, GlassDose.flow(1, 0, 1));
        m.sample(7, 0, 63, s);
        expect(s.arms() == 6 && !m.alive(2)); // clock rewind
    }
}
