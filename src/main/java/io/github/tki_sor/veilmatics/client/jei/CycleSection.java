package io.github.tki_sor.veilmatics.client.jei;

import java.util.List;
import java.util.Locale;

/// The four shots of the rotatable demonstration correspond to several smaller pickable
/// parts on the bench. Use the same interval for the moving title and the held instant.
enum CycleSection {
    FILL(0, .085, .10, new Part(45, 79, 21, 13)),
    FEED(1, .165, .22, new Part(9, 46, 56, 13)),
    CURRENT(2, .32, .38, new Part(69, 41, 62, 20)),
    DEPOSIT(2, .61, .76, new Part(69, 61, 62, 27)),
    COLLECT(3, .9, 1, new Part(78, 88, 59, 17), new Part(131, 43, 9, 15)),
    MAKEUP(0, .061, .07, new Part(45, 56, 44, 22)),
    STOKE(1, .09, .115, new Part(29, 86, 23, 20)),
    FIRE(1, .185, .22, new Part(52, 81, 37, 25)),
    STEAM(1, .267, .29, new Part(49, 34, 42, 22), new Part(62, 22, 58, 12)),
    SPIN(2, .425, .46, new Part(99, 37, 39, 34), new Part(138, 39, 38, 28),
            new Part(176, 46, 24, 16)),
    VENT(3, .68, 1, new Part(105, 77, 29, 35)),
    CONDENSE(3, .58, .68, new Part(100, 82, 25, 9), new Part(125, 83, 15, 24)),
    RECOVER(3, .8, 1, new Part(91, 65, 9, 48), new Part(100, 108, 35, 5)),
    PRIME(0, .061, .07, new Part(45, 56, 44, 22));

    static final List<CycleSection> CELL = List.of(FILL, FEED, CURRENT, DEPOSIT, COLLECT);
    static final List<CycleSection> OPEN = List.of(MAKEUP, STOKE, FIRE, STEAM, SPIN, VENT);
    static final List<CycleSection> LOOP = List.of(PRIME, STOKE, FIRE, STEAM, SPIN, CONDENSE, RECOVER);

    final String key = name().toLowerCase(Locale.ROOT);
    final int sceneStep;
    final double stop;
    private final double end;
    final Part[] parts;

    CycleSection(int sceneStep, double stop, double end, Part... parts) {
        this.sceneStep = sceneStep;
        this.stop = stop;
        this.end = end;
        this.parts = parts;
    }

    static CycleSection at(List<CycleSection> cycle, double phase) {
        for (var section : cycle) if (phase < section.end) return section;
        return cycle.getLast();
    }

    boolean covers(double x, double y) {
        for (var part : parts) if (part.contains(x, y)) return true;
        return false;
    }

    record Part(int x, int y, int width, int height) {
        boolean contains(double px, double py) {
            return x <= px && px < x + width && y <= py && py < y + height;
        }
    }
}
