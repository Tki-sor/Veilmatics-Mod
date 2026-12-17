package io.github.tki_sor.veilmatics.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/// The book travels on a change of orders. Meter readings carry only the
/// current study's receipts, and only when a bench has delivered a sample.
public record ResearchView(long revision, Book book, Meter meter) {
    public static final int SAMPLE_J = 4_000;
    public static final int ANALYZER_W = 2_000;
    public static final ResearchView EMPTY = new ResearchView(0, Book.EMPTY, Meter.IDLE);

    public enum Status { IDLE, PAUSED, NO_LAB, MISSING, OFFLINE, WORKING }

    /// Disjoint counts. One powered test is no longer a spare slide on the rack.
    /// The order is that of the current technology's bundled material bill.
    public record Supply(int active, int stocked, int scheduled) {
        public Supply(int active, int stocked) { this(active, stocked, 0); }
        private static final Supply NONE = new Supply(0, 0);
    }

    public record Meter(Status status, int stations, int busy, long watts, long inFlightJ,
                        int waiting, int offline, int held, long demandW, List<Supply> supply, long ratedW,
                        int lastSlideTicks, long idleCreditJ) {
        public Meter { supply = List.copyOf(supply); }

        public Meter(Status status, int stations, int busy, long watts, long inFlightJ,
                     int waiting, int offline, int held, long demandW, List<Supply> supply, long ratedW) {
            this(status, stations, busy, watts, inFlightJ, waiting, offline, held, demandW, supply, ratedW, 0, 0);
        }

        public static final Meter IDLE = new Meter(Status.IDLE, 0, 0, 0, 0);

        public Meter(Status status, int stations, int busy, long watts, long inFlightJ,
                     int waiting, int offline, int held, long demandW, List<Supply> supply) {
            this(status, stations, busy, watts, inFlightJ, waiting, offline, held, demandW, supply,
                    (long) stations * ANALYZER_W);
        }

        public Meter(Status status, int stations, int busy, long watts, long inFlightJ) {
            this(status, stations, busy, watts, inFlightJ, 0, 0, 0, 0, List.of());
        }
    }

    public record Book(int version, String project, boolean paused, List<String> queue, List<String> known,
                       Map<String, Map<String, BigInteger>> samples) {
        public static final Book EMPTY = new Book(0, "", false, List.of(), List.of(), Map.of());

        /// Save by registry name, not raw numeric IDs or positions in the tree.
        /// A definition can disappear and return without losing its receipts.
        public Book {
            known = List.copyOf(known);
            queue = List.copyOf(queue);
            var frozen = new LinkedHashMap<String, Map<String, BigInteger>>();
            samples.forEach((tech, entries) -> frozen.put(tech, Map.copyOf(entries)));
            samples = Map.copyOf(frozen);
        }

        private static final Codec<BigInteger> UNITS = Codec.STRING.xmap(amount -> {
            try {
                return new BigInteger(amount).max(BigInteger.ZERO);
            } catch (NumberFormatException invalid) {
                return BigInteger.ZERO;
            }
        }, BigInteger::toString);

        public static final Codec<Map<String, BigInteger>> COUNTS = Codec.unboundedMap(Codec.STRING, UNITS);

        public static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("version", 0).forGetter(Book::version),
                Codec.STRING.optionalFieldOf("project", "").forGetter(Book::project),
                Codec.BOOL.optionalFieldOf("paused", false).forGetter(Book::paused),
                Codec.STRING.listOf().optionalFieldOf("queue", List.of()).forGetter(Book::queue),
                Codec.STRING.listOf().optionalFieldOf("known", List.of()).forGetter(Book::known),
                Codec.unboundedMap(Codec.STRING, COUNTS)
                        .optionalFieldOf("samples", Map.of()).forGetter(Book::samples)
        ).apply(i, Book::new));
    }

    public String project() { return book.project(); }
    public boolean paused() { return book.paused(); }
    public List<String> queue() { return book.queue(); }
    public boolean known(String id) { return book.known().contains(id); }
    public long inFlightJ() { return meter.inFlightJ(); }
    public long watts() { return meter.watts(); }
    public int stations() { return meter.stations(); }
    public int busy() { return meter.busy(); }
    public Status status() { return meter.status(); }
    public int waiting() { return meter.waiting(); }
    public int offline() { return meter.offline(); }
    public int held() { return meter.held(); }
    public long ratedW() { return meter.ratedW(); }
    public long demandW() { return meter.demandW(); }
    public int active(Item item) { return supply(item).active(); }
    public int stocked(Item item) { return supply(item).stocked(); }

    /// Reserved on outgoing belts. These are neither received parts nor paid samples.
    public int scheduled(Item item) { return supply(item).scheduled(); }

    private Supply supply(Item item) {
        if (meter.supply().isEmpty()) return Supply.NONE;
        var tech = TechTree.find(project());
        if (tech == null || tech.costs().size() != meter.supply().size()) return Supply.NONE;
        for (int i = 0; i < tech.costs().size(); i++)
            if (tech.costs().get(i).item() == item) return meter.supply().get(i);
        return Supply.NONE;
    }

    public int efficiency() {
        return ratedW() == 0 ? 0 : Math.clamp(Math.round(watts() * 100d / ratedW()), 0, 100);
    }

    /// Use absolute totals: a login snapshot and a broadcast can coincide.
    /// A late meter update must never be credited to a different project.
    public ResearchView update(long order, Meter live, Map<String, BigInteger> totals) {
        if (order != revision) return this;
        if (totals.isEmpty() || project().isEmpty()) return new ResearchView(order, book, live);
        var table = new LinkedHashMap<>(book.samples());
        table.put(project(), totals);
        var next = new Book(book.version(), project(), paused(), queue(), book.known(), table);
        return new ResearchView(order, next, live);
    }

    public static String key(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    /// A patch may change a bill. Keep every original receipt in the save,
    /// but never let extra plates pay for a missing cable on today's meter.
    private static BigInteger credit(Map<String, BigInteger> entries, Item item, BigInteger total) {
        return entries.getOrDefault(key(item), BigInteger.ZERO).min(total);
    }

    public BigInteger paid(String id, Item item) {
        var tech = TechTree.find(id);
        var entries = book.samples().get(id);
        if (tech == null || entries == null) return BigInteger.ZERO;
        return credit(entries, item, tech.samples(item));
    }

    public BigInteger remaining(String id, Item item) {
        var tech = TechTree.find(id);
        if (tech == null || known(id)) return BigInteger.ZERO;
        var total = tech.samples(item);
        var entries = book.samples().get(id);
        return entries == null ? total : total.subtract(credit(entries, item, total));
    }

    public BigInteger required(String id) {
        var tech = TechTree.find(id);
        return tech == null ? BigInteger.ZERO : tech.joules();
    }

    public BigInteger invested(String id) {
        var entries = book.samples().get(id);
        if (entries == null || entries.isEmpty()) return BigInteger.ZERO;
        var tech = TechTree.find(id);
        if (tech == null) return BigInteger.ZERO;
        var sum = BigInteger.ZERO;
        for (var cost : tech.costs()) sum = sum.add(credit(entries, cost.item(), cost.total()));
        return sum.multiply(BigInteger.valueOf(SAMPLE_J));
    }
}
