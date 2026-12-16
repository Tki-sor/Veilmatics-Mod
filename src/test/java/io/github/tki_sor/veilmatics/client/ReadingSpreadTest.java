package io.github.tki_sor.veilmatics.client;

/// K can show the same diagram on a 320×240 logical screen and on a larger
/// desktop. No translation should have to pad or abbreviate its lines to fit.
public final class ReadingSpreadTest {
    private ReadingSpreadTest() {}

    public static void main(String[] args) {
        for (int rows = 1; rows <= 12; rows++) {
            for (int body = 0; body <= 40; body++) {
                for (int note = 0; note <= 40; note++) check(rows, body, note);
            }
        }
        var natural = ReadingSpread.fit(8, 3, 6, 0);
        if (natural.end() != 3 || natural.pages() != 2)
            throw new AssertionError("Keep the instructions and note on separate leaves if both fit.");
    }

    private static void check(int rows, int body, int note) {
        int lines = body + note;
        int pages = Math.max(1, Math.ceilDiv(lines, rows));
        int end = 0;
        for (int index = 0; index < pages; index++) {
            var slice = ReadingSpread.fit(rows, body, note, index);
            if (slice.pages() != pages || slice.index() != index || slice.start() != end
                    || slice.end() - end > rows || lines > 0 && slice.end() <= end)
                throw new AssertionError("Skipped or duplicated text: " + slice);
            end = slice.end();
        }
        if (end != lines || ReadingSpread.fit(rows, body, note, -1).index() != 0
                || ReadingSpread.fit(rows, body, note, 9999).index() != pages - 1)
            throw new AssertionError("Reflow beyond the old page count");
    }
}
