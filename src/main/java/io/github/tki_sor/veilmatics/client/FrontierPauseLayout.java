package io.github.tki_sor.veilmatics.client;

/** Logical GUI coordinates. Minecraft alone converts them to framebuffer pixels. */
record FrontierPauseLayout(int left, int header, int step, int rowHeight, int leaveGap, int rows) {
    static final int WIDTH = 152;
    static final float TEXT_SCALE = 1.3f;
    static final float LAMP_SCALE = 0.65f;
    private static final int MIN_HEADER = 44; // Keep text below Minecraft's now-playing overlay.
    private static final int TITLE_GAP = 20;
    private static final int BOTTOM = 8;
    private static final int MIN_STEP = 18;
    private static final int MAX_STEP = 23;

    /** Not enough space for a single column: leave the native pause menu untouched. */
    static FrontierPauseLayout fit(int width, int height, int rows, int iconSpan, int iconHeight) {
        if (width < WIDTH + 24 || iconSpan > WIDTH) return null;
        int rowSpace = height - MIN_HEADER - TITLE_GAP - iconHeight - BOTTOM;
        if (rowSpace < rows * MIN_STEP) return null;
        int step = Math.min(MAX_STEP, rowSpace / rows);
        int leaveGap = Math.min(8, rowSpace - step * rows);
        int packed = TITLE_GAP + step * rows + leaveGap + iconHeight;
        int header = Math.clamp((height - packed) / 2 + 10, MIN_HEADER, height - packed - BOTTOM);
        int left = Math.clamp(width / 24, 12, width - WIDTH - 12);
        return new FrontierPauseLayout(left, header, step, Math.min(22, step - 1), leaveGap, rows);
    }

    int center() { return left + WIDTH / 2; }

    int rowY(int row) {
        return header + TITLE_GAP + step * row + (row == rows - 1 ? leaveGap : 0);
    }

    int iconY() { return header + TITLE_GAP + step * rows + leaveGap; }
}
