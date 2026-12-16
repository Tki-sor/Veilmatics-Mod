package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.simulation.CamScore;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/// JEI rebuilds its layouts on back and forward. A slip follows the lookup, not the
/// recipe ID alone: two separate searches for a boiler can demonstrate different loads.
/// No world, menu, item, JEI layout or screen is retained.
public final class ProcessJournal {
    private static final Map<Object, Leaf> pages = new WeakHashMap<>();
    private static @Nullable Leaf current;
    private static List<Identifier> opening = List.of();
    private static @Nullable CamScore pattern;
    private static TraceLookup.@Nullable Cue chart;

    static void fromChart(TraceLookup.Cue entry, Runnable show) {
        var parent = chart;
        chart = entry;
        try {
            show.run();
        } finally {
            chart = parent;
        }
    }

    private ProcessJournal() {}

    /// JEI accepts the lookup synchronously on the client thread, but can
    /// construct its pages later. Do not leak a rejected request to the next U/R.
    static void fromMachine(List<Identifier> boosted, Runnable show) {
        var outer = opening;
        opening = List.copyOf(boosted);
        try {
            show.run();
        } finally {
            opening = outer;
        }
    }

    static void fromDrum(CamScore drawing, Runnable show) {
        var outer = pattern;
        pattern = drawing;
        try {
            show.run();
        } finally {
            pattern = outer;
        }
    }

    public static void turn(Object lookup) {
        current = pages.computeIfAbsent(lookup, ignored -> new Leaf(opening, pattern));
    }

    public static void close() {
        current = null;
        pages.clear();
    }

    /// Called by the recipe screen's button factory. During indexing and bookmark
    /// previews JEI also creates diagrams, but those must not change the live controls.
    static void revisit(ProcessPlate page) {
        if (current == null) return;
        var id = page.recipe.id();
        var previous = current.previews.putIfAbsent(id, page.preview());
        if (previous != null) page.restore(previous);
        else if (current.chart != null && page instanceof TracePlate bench) bench.cue(current.chart);
        else if (current.pattern != null && page instanceof InterlockPlate bench) bench.seed(current.pattern);
        else if (current.boosted.contains(id)) page.selectUpgrade(true);
    }

    private static final class Leaf {
        final TraceLookup.@Nullable Cue chart = ProcessJournal.chart;
        final List<Identifier> boosted;
        final Map<Identifier, ProcessPreview> previews = new HashMap<>();

        final @Nullable CamScore pattern;

        Leaf(List<Identifier> boosted, @Nullable CamScore pattern) {
            this.boosted = boosted;
            this.pattern = pattern;
        }
    }
}
