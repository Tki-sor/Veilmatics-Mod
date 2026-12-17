package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;

/// The three outlets follow the machine, not the compass. A drawing copies
/// the enabled exits; only a placed splitter keeps the next delivery cursor.
final class SplitIndex {
    static final int FRONT = 1, LEFT = 2, RIGHT = 4;
    private static final int ALL = FRONT | LEFT | RIGHT;

    private SplitIndex() {}

    static int cycle(int mask) {
        return switch (mask) {
            case 0 -> FRONT | RIGHT;
            case FRONT | RIGHT -> FRONT | LEFT;
            case FRONT | LEFT -> LEFT | RIGHT;
            case LEFT | RIGHT -> ALL;
            default -> 0;
        };
    }

    static boolean valid(int mask) {
        return (mask & ~ALL) == 0 && Integer.bitCount(mask) >= 2;
    }

    static Direction side(Direction front, int slot) {
        return switch (slot) {
            case 1 -> front.getCounterClockWise();
            case 2 -> front.getClockWise();
            default -> front;
        };
    }

    static boolean opens(int mask, Direction front, Direction toward) {
        if (mask == 0) return true;
        if (toward == front) return (mask & FRONT) != 0;
        if (toward == front.getClockWise()) return (mask & RIGHT) != 0;
        return toward == front.getCounterClockWise() && (mask & LEFT) != 0;
    }

    static int due(int index) {
        int mask = index >>> 2;
        int after = mask & (-1 << (index & 3));
        return Integer.numberOfTrailingZeros(after != 0 ? after : mask);
    }
}
