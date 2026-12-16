package io.github.tki_sor.veilmatics.client;

/// Split already wrapped text into leaves. If the two paragraphs each fit a
/// leaf, keep that natural break. Otherwise balance long text so that a lone
/// last line isn't left on a page of its own. End is exclusive.
record ReadingSpread(int index, int pages, int start, int end) {
    static ReadingSpread fit(int rows, int body, int note, int requested) {
        int lines = body + note;
        int pages = Math.max(1, Math.ceilDiv(lines, rows));
        int page = Math.clamp(requested, 0, pages - 1);
        if (pages == 2 && body <= rows && note <= rows) {
            return page == 0 ? new ReadingSpread(0, 2, 0, body) : new ReadingSpread(1, 2, body, lines);
        }
        int base = lines / pages;
        int extra = lines % pages;
        int start = page * base + Math.min(extra, page);
        return new ReadingSpread(page, pages, start, start + base + (page < extra ? 1 : 0));
    }
}
