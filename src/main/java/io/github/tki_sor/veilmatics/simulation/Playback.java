package io.github.tki_sor.veilmatics.simulation;

/// Compiled on loading a roll, never in a neighbour callback. A game tick
/// containing two contact transitions must not be shortened to one: each
/// gets one observable step. Later holds still last their original duration.
public final class Playback {
    public static final int NORMAL = 1;
    private final TraceRoll sheet;
    private final int scale;
    private final int[] stops;

    public Playback(TraceRoll sheet, int scale) {
        this.sheet = sheet;
        this.scale = normalize(scale);
        if (sheet.blank()) {
            stops = new int[] {0};
            return;
        }
        int n = sheet.points().size();
        stops = new int[n + 1];
        for (int i = 0; i < n; i++) {
            int until = i + 1 == n ? sheet.ticks() : sheet.time(i + 1);
            int span = this.scale * (until - sheet.time(i));
            stops[i + 1] = stops[i] + Math.max(1, span);
        }
    }

    private static int normalize(int scale) {
        return switch (scale) {
            case 2, 4 -> scale;
            default -> NORMAL;
        };
    }

    public TraceRoll sheet() { return sheet; }
    public int scale() { return scale; }
    public boolean empty() { return sheet.blank(); }
    public int length() { return stops.length - 1; }
    public int ticks() { return stops[length()]; }
    public int stretched() { return ticks() - scale * sheet.ticks(); }
    public int at(int index) { return stops[index]; }
    public int dwell(int index) { return at(index + 1) - at(index); }

    public Playback slower() {
        return new Playback(sheet, scale == 4 ? NORMAL : scale * 2);
    }

    /// A tick at the trailing end means the deck has released all contacts.
    public int indexAt(int tick) {
        if (tick < 0 || tick >= ticks()) return -1;
        int low = 0, high = length() - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (at(mid) <= tick) low = mid;
            else high = mid - 1;
        }
        return low;
    }

    /// -1 denotes either the idle frame (cursor) or all signals (lane).
    public int step(int cursor, int lane, boolean forward) {
        int direction = forward ? 1 : -1;
        int at = cursor < 0 ? length() : cursor;
        for (int seek = 1; seek <= length() + 1; seek++) {
            int i = Math.floorMod(at + seek * direction, length() + 1);
            if (lane < 0 || i > 0 && i < length() && sheet.moved(i, lane))
                return i == length() ? -1 : i;
        }
        return cursor;
    }

    /// Four little-endian nibbles in N E S W order. The top of the drawing
    /// follows the green tab on the deck, not the player's camera.
    public int drive(int index, int green) {
        if (index < 0 || index >= length()) return 0;
        int word = sheet.levels(index);
        int turn = 4 * (green & 3);
        return ((word << turn) | (word >>> (16 - turn))) & 0xffff;
    }

    public static int strength(int drive, int port) {
        return drive >>> (4 * (port & 3)) & 15;
    }

    public static int maximum(int drive) {
        return Math.max(Math.max(strength(drive, 0), strength(drive, 2)),
                Math.max(strength(drive, 1), strength(drive, 3)));
    }
}
