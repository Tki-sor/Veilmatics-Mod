package io.github.tki_sor.veilmatics.client;

import org.jspecify.annotations.Nullable;

/// The technology screen remains usable without a recipe viewer installed.
public final class TechnologyGuide {
    public interface Handbook {
        boolean contains(String techId);
        boolean open(String techId);
    }

    private static @Nullable Handbook handbook;

    private TechnologyGuide() {}

    public static void bind(@Nullable Handbook next) {
        handbook = next;
    }

    public static boolean canOpen(String techId) {
        return handbook != null && handbook.contains(techId);
    }

    public static boolean open(String techId) {
        return handbook != null && handbook.open(techId);
    }
}
