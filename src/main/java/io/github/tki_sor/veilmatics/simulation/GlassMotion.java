package io.github.tki_sor.veilmatics.simulation;

/// Six independent, temporary leases per observed pipe. Different legs can stop
/// and restart without erasing one another. No level, inventory or route search.
/// The animation is a bounded indication of committed movement, not storage.
public final class GlassMotion {
    private final long[] received = new long[6];
    private final byte[] rise = new byte[6];
    private final byte[] fall = new byte[6];
    private final byte[] speed = new byte[6];
    private int routes, doses;
    private long newest, deadline, offsets;

    /// Reused once per extraction; only packed primitives are sent to the drawing thread.
    public static final class Snapshot {
        private int route, strongest, widths, rates, brakes;
        private long offsets;
        public long offsets() { return offsets; }
        public int offset(int side) { return (int) (offsets >>> (side * 8)) & 255; }
        public int route() { return route; }
        public int arms() { return GlassTransit.arms(route); }
        public int widths() { return widths; }
        public int rates() { return rates; }
        public int brakes() { return brakes; }
        public float fullness() { return strongest / 31f; }
        public int width(int side) { return widths >>> (5 * side) & 31; }
        public int rate(int side) { return rates >>> (3 * side) & 7; }
        public int brake(int side) { return brakes >>> (3 * side) & 7; }
        public boolean covers(int connected) {
            for (int bits = connected & GlassDose.SIDES; bits != 0; bits &= bits - 1)
                if (width(Integer.numberOfTrailingZeros(bits)) < 31) return false;
            return true;
        }
    }

    public void accept(long now, int ports, int flow) {
        boolean reverse = (ports & 128) != 0;
        int next = GlassTransit.route(flow & 7, ports, reverse);
        int delay = GlassDose.delay(flow, reverse);
        int band = flow >>> 5 & 7;
        // The front travels for a few ticks. The brake clock must be shared:
        // adding the depth delay here makes the two sides of a seam drift apart.
        boolean hot = (ports & 64) != 0;
        if (now < newest) routes = 0;
        for (int mask = GlassTransit.arms(next); mask != 0; mask &= mask - 1) {
            int index = Integer.numberOfTrailingZeros(mask);
            int bit = 1 << index;
            int pair = bit | bit << 6;
            boolean known = (routes & pair) != 0;
            long elapsed = now - received[index];
            boolean simultaneous = known && elapsed == 0;
            boolean warm = known && elapsed >= 0 && elapsed < fall[index];
            // Expired arms may not have been sampled off camera. A dry restart
            // has no cadence, regardless of which half of the seam was visible.
            boolean continuing = warm && (routes & pair) == (next & pair);
            int interval = continuing ? (int) elapsed : 0;
            int shift = 3 * index;
            int previous = doses >>> shift & 7;
            boolean keep = simultaneous && band <= previous;
            int rate = keep ? speed[index] : GlassDose.speed(band, interval);
            int hold = keep ? fall[index] : GlassDose.hold(band, hot, interval);
            int dose = simultaneous ? Math.max(band, previous) : band;
            doses = (doses & ~(7 << shift)) | (dose << shift);
            int b = index * 8;
            int phase = 0;
            if (continuing) {
                int brake = (int) Math.max(0, elapsed - fall[index] + 8);
                phase = GlassFilm.handoff(now, (int) (offsets >>> b) & 255, speed[index],
                        simultaneous ? Math.max(speed[index], rate) : rate, brake, hot);
            }
            offsets = offsets & ~(255L << b) | (long) phase << b;
            if (simultaneous) {
                rise[index] = (byte)Math.min(rise[index], delay);
                fall[index] = (byte)Math.max(fall[index], hold);
                speed[index] = (byte)Math.max(speed[index], rate);
            } else {
                rise[index] = (byte)(warm ? Math.max(-3, rise[index] - elapsed) : delay);
                fall[index] = (byte)hold;
                speed[index] = (byte)rate;
                routes &= ~pair;
            }
            routes |= next & pair;
            received[index] = now;
        }
        newest = now;
        deadline = now;
        for (int mask = GlassTransit.arms(routes); mask != 0; mask &= mask - 1) {
            int i = Integer.numberOfTrailingZeros(mask);
            deadline = Math.max(deadline, received[i] + fall[i]);
        }
    }

    public boolean alive(long now) { return routes != 0 && now >= newest && now <= deadline; }

    /// A machine lip should not splash when an unrelated branch of the same tee is fed.
    public float delivery(long now, int face) {
        int bit = 1 << face;
        if ((routes & bit) != 0 || (routes & (bit << 6)) == 0) return 0;
        long age = now - received[face] - Math.max(0, rise[face]);
        return age < 0 || age >= 12 || !alive(now) ? 0 : 1f - age / 12f;
    }

    /// Read the last actual outlet grade, not the windowed speed or total pipe dose.
    public int deliveryBand(long now, int face) {
        return delivery(now, face) > 0 ? (doses >>> (3 * face)) & 7 : -1;
    }

    /// Revoke leases when a physical end disappears, even if the tube has not
    /// been on camera since the last delivery. Stop at an intact alternative:
    /// losing one outlet of a tee cannot cancel its other running outlet.
    public int unplug(int mask, long now) {
        if (!alive(now)) {
            routes = 0;
            return 0;
        }
        for (int bits = GlassTransit.arms(routes); bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            if (now - received[i] >= fall[i]) routes &= ~(65 << i);
        }
        int in = routes & 63, out = routes >>> 6 & 63;
        int cut = mask & (in | out);
        if ((cut & in) != 0 && (in & ~cut) == 0) cut |= out;
        if ((cut & out) != 0 && (out & ~cut) == 0) cut |= in;
        routes &= ~(cut | (cut << 6));
        return cut;
    }

    public void sample(long now, float partial, int connected, Snapshot sample) {
        sample.offsets = 0;
        sample.route = sample.strongest = sample.widths = sample.rates = sample.brakes = 0;
        if (!alive(now)) return;
        int attached = connected & GlassDose.SIDES;
        routes &= attached | attached << 6;
        for (int bits = GlassTransit.arms(routes); bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            long start = received[i] + rise[i], end = received[i] + fall[i];
            int pair = (1 << i) | (1 << (i + 6));
            if (now >= end) {
                routes &= ~pair;
                continue;
            }
            float pressure = GlassTransit.pressure(now, partial, start, end);
            if (pressure <= 0) continue;
            int radius = Math.max(1, Math.round(31 * (float)Math.sqrt(pressure)));
            sample.strongest = Math.max(sample.strongest, radius);
            sample.widths |= radius << (i * 5);
            sample.route |= routes & pair;
            if ((routes & pair) == pair) continue; // opposite strokes in the same instant
            sample.offsets |= offsets & (255L << (i * 8));
            sample.rates |= speed[i] << (i * 3);
            sample.brakes |= (int)Math.max(0, now - end + 8) << (i * 3);
        }
    }
}
