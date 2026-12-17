package io.github.tki_sor.veilmatics.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/// The book travels on a change of orders or receipt of a specimen. Meter
/// readings travel separately: an idle factory needs no polling or heartbeat.
public record ResearchView(long revision, Book book, Meter meter) {
    public static final int SAMPLE_J = 4_000;
    public static final ResearchView EMPTY = new ResearchView(0, Book.EMPTY, Meter.IDLE);

    public enum Status { IDLE, PAUSED, NO_LAB, MISSING, OFFLINE, WORKING }

    public record Meter(Status status, int stations, int busy, long watts, long inFlightJ) {
        public static final Meter IDLE = new Meter(Status.IDLE, 0, 0, 0, 0);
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

        public static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("version", 0).forGetter(Book::version),
                Codec.STRING.optionalFieldOf("project", "").forGetter(Book::project),
                Codec.BOOL.optionalFieldOf("paused", false).forGetter(Book::paused),
                Codec.STRING.listOf().optionalFieldOf("queue", List.of()).forGetter(Book::queue),
                Codec.STRING.listOf().optionalFieldOf("known", List.of()).forGetter(Book::known),
                Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, UNITS))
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

    public static String key(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    public BigInteger paid(String id, Item item) {
        return book.samples().getOrDefault(id, Map.of()).getOrDefault(key(item), BigInteger.ZERO);
    }

    public BigInteger remaining(String id, Item item) {
        var tech = TechTree.find(id);
        if (tech == null || known(id)) return BigInteger.ZERO;
        var amount = BigInteger.ZERO;
        for (var cost : tech.costs()) if (cost.item() == item)
            amount = amount.add(BigInteger.valueOf(cost.count()));
        return amount.multiply(BigInteger.valueOf(tech.cycles())).subtract(paid(id, item)).max(BigInteger.ZERO);
    }

    public BigInteger required(String id) {
        var tech = TechTree.find(id);
        if (tech == null) return BigInteger.ZERO;
        var units = BigInteger.ZERO;
        for (var cost : tech.costs()) units = units.add(BigInteger.valueOf(cost.count()));
        return units.multiply(BigInteger.valueOf(tech.cycles())).multiply(BigInteger.valueOf(SAMPLE_J));
    }

    public BigInteger invested(String id) {
        var sum = BigInteger.ZERO;
        for (var count : book.samples().getOrDefault(id, Map.of()).values()) sum = sum.add(count);
        return sum.multiply(BigInteger.valueOf(SAMPLE_J));
    }
}
