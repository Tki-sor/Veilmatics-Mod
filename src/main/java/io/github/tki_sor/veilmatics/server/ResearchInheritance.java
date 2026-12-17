package io.github.tki_sor.veilmatics.server;

import com.google.gson.Gson;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.ResearchView;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/// Version-one abilities and paid work, not a general-purpose recipe substitution.
/// New orders can only request materials in the current catalogue.
final class ResearchInheritance {
    private record Split(String from, String child) {}
    private record Replacement(String project, String from, String to) {}
    private record Table(List<Split> abilities, List<Replacement> specimens) {}

    private static final Table V1 = read();

    private ResearchInheritance() {}

    private static Table read() {
        String path = "/data/" + Veilmatics.MOD_ID + "/research/inheritance.json";
        try (var stream = ResearchInheritance.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing " + path);
            var reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
            return new Gson().fromJson(reader, Table.class);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read " + path, ex);
        }
    }

    static void restore(List<String> purchased, Set<String> known, Map<String, Map<String, BigInteger>> orders) {
        for (var branch : V1.abilities) if (purchased.contains(branch.from)) known.add(branch.child);
        for (var change : V1.specimens) {
            var row = orders.get(change.project);
            if (row == null) continue;
            var paid = row.get(change.from);
            // Keep the original receipt. Only current cost keys are counted;
            // a previously imported receipt is not a second purchase.
            if (paid != null) row.merge(change.to, paid, BigInteger::max);
        }
    }

    /// A specimen already under the microscope still has its old physical
    /// item. Honour its energy against the new bill without giving away a
    /// freshly manufactured item if the player takes it off the tray.
    static Item subject(String project, Item stored) {
        for (var change : V1.specimens)
            if (project.equals(change.project) && ResearchView.key(stored).equals(change.from))
                return BuiltInRegistries.ITEM.getOptional(Identifier.parse(change.to)).orElse(stored);
        return stored;
    }
}
