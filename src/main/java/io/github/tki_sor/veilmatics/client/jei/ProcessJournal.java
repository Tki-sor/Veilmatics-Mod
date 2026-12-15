package io.github.tki_sor.veilmatics.client.jei;

import java.util.HashMap;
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

    private ProcessJournal() {}

    public static void turn(Object lookup) {
        current = pages.computeIfAbsent(lookup, ignored -> new Leaf());
    }

    public static void close() {
        current = null;
        pages.clear();
    }

    /// Called by the recipe screen's button factory. During indexing and bookmark
    /// previews JEI also creates diagrams, but those must not change the live controls.
    static void revisit(ProcessPlate page) {
        if (current == null) return;
        var previous = current.previews.putIfAbsent(page.recipe.id(), page.preview());
        if (previous != null) page.restore(previous);
    }

    private static final class Leaf {
        final Map<Identifier, ProcessPreview> previews = new HashMap<>();
    }
}
