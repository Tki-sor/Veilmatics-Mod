package io.github.tki_sor.veilmatics.simulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/// Half-second snapshots on the back of a shift card. Never derive these
/// marks from yield or from an energy ratio. Unknown samples stay unpunched.
public final class ShiftStrip {
    public static final int SPACING = Electrical.TICKS_PER_SECOND / 2;
    public static final int FIRST = SPACING / 2;
    public static final int SIZE = ShiftBook.PERIOD / SPACING;
    public static final int PER_BIN = ShiftBook.WIDTH / SPACING;
    public static final int IDLE = 1, RUN = 2, MATERIAL = 3, DRY = 4, POWER = 5, JAM = 6, HELD = 7;
    public static final int BILLET = 8, FORMED = 16;
    public static final int MAX = 0x3fff;
    private final int[] marks = new int[SIZE];
    private int length;

    public void clear() { Arrays.fill(marks, 0); length = 0; }
    public int at(int sample) { return marks[sample]; }
    public int length() { return length; }
    public static int point(int sample) { return FIRST + SPACING * sample; }

    /// An early wake is harmless; missing samples must never be filled with
    /// a later state. The last wake is the boundary itself, not 60.25 s.
    public static int next(int elapsed) {
        if (elapsed < FIRST) return FIRST;
        return Math.min(ShiftBook.PERIOD, point(1 + (elapsed - FIRST) / SPACING));
    }

    public static int index(int elapsed) {
        if (elapsed < FIRST || elapsed >= ShiftBook.PERIOD || (elapsed - FIRST) % SPACING != 0) return -1;
        return (elapsed - FIRST) / SPACING;
    }

    public void stamp(int index, int reading) {
        if (index < length || index >= SIZE || !valid(reading)) return;
        marks[index] = reading;
        length = index + 1;
    }

    public static int flag(int reading) { return (reading & 7) == 0 ? reading : reading & 7; }
    public static int port(int reading) { return (reading & 7) == 0 ? 0 : (reading >>> 3) & 15; }
    public static int side(int reading) { return (reading >>> 7) & 7; }
    public static int recipe(int reading) { return (reading >>> 10) & 15; }
    public static boolean alert(int reading) {
        int code = flag(reading);
        return code >= MATERIAL && code <= HELD;
    }

    public static int issue(int flag, int port, int side, int recipe) {
        if (!alert(flag) || port < 1 || port > 14 || side < 1 || side > 6) return flag;
        if (recipe < 0 || recipe > 15) recipe = 0;
        return flag | (port << 3) | (side << 7) | (recipe << 10);
    }

    private static boolean valid(int value) {
        if (value < 0 || value > MAX) return false;
        if (value <= 7 || value == BILLET || value == FORMED) return true;
        return alert(value) && port(value) >= 1 && port(value) <= 14 && side(value) >= 1 && side(value) <= 6;
    }

    public List<Integer> marks() {
        var copy = new ArrayList<Integer>(length);
        for (int i = 0; i < length; i++) copy.add(marks[i]);
        return List.copyOf(copy);
    }

    public static boolean valid(List<Integer> source, int age) {
        if (source.size() > SIZE || !source.isEmpty() && point(source.size() - 1) > age) return false;
        for (int word : source) if (!valid(word)) return false;
        return true;
    }

    public void restore(List<Integer> source, int age) {
        clear();
        if (!valid(source, age)) return;
        for (int word : source) marks[length++] = word;
    }
}
