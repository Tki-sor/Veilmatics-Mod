package io.github.tki_sor.veilmatics.client;

/** Pause layout geometry, without Minecraft, modern text rendering or an actual mouse. */
public final class FrontierPauseLayoutTest {
    private FrontierPauseLayoutTest() {}

    public static void main(String[] args) {
        reverseWhilePaused();
        // UI scale 4 -> 5 previously crossed 324 logical pixels on this framebuffer.
        sweepScales(2560, 1500, 3, 6);
        sweepScales(2048, 1195, 3, 5);
        // The default 6× vanilla scale should closely match the old artwork at 4×.
        check(Math.abs(6 * FrontierPauseLayout.TEXT_SCALE - 8) <= 0.5f, "default text stays compact");
        check(Math.abs(6 * FrontierPauseLayout.LAMP_SCALE - 4) <= 0.5f, "default lamp stays compact");
        var defaultPause = FrontierPauseLayout.fit(427, 250, 6, 60, 20);
        check(defaultPause != null && defaultPause.iconY() + 20 <= 230, "default icon row leaves breathing space");
        for (int rows : new int[]{6, 7}) {
            check(FrontierPauseLayout.fit(320, 240, rows, 60, 22) != null, "compact standard GUI should fit");
            check(FrontierPauseLayout.fit(FrontierPauseLayout.WIDTH + 23, 240, rows, 60, 22) == null, "narrow screens use native fallback");
            check(FrontierPauseLayout.fit(320, 180, rows, 60, 22) == null, "short screens use native fallback");
            check(FrontierPauseLayout.fit(320, 240, rows, FrontierPauseLayout.WIDTH + 1, 22) == null, "unknown or oversized icon row stays native");
            for (int width = 224; width <= 700; width += 13) {
                for (int height = 190; height <= 420; height += 7) {
                    var layout = FrontierPauseLayout.fit(width, height, rows, 60, 22);
                    if (layout != null) checkGeometry(layout, width, height, 22);
                }
            }
        }
        System.out.println("FrontierPauseLayoutTest OK");
    }

    private static void sweepScales(int width, int height, int first, int last) {
        for (int rows : new int[]{6, 7}) {
            float previousTextPixels = 0;
            float previousLampPixels = 0;
            for (int gui = first; gui <= last; gui++) {
                int logicalWidth = Math.ceilDiv(width, gui);
                int logicalHeight = Math.ceilDiv(height, gui);
                var layout = FrontierPauseLayout.fit(logicalWidth, logicalHeight, rows, 60, 22);
                check(layout != null, "normal scale " + gui + " must not fall back at viewport " + width + "×" + height);
                checkGeometry(layout, logicalWidth, logicalHeight, 22);
                float nextTextPixels = gui * FrontierPauseLayout.TEXT_SCALE;
                float nextLampPixels = gui * FrontierPauseLayout.LAMP_SCALE;
                check(nextTextPixels > previousTextPixels && nextLampPixels > previousLampPixels,
                        "physical display must increase with the Minecraft GUI scale");
                previousTextPixels = nextTextPixels;
                previousLampPixels = nextLampPixels;
            }
        }
    }

    private static void checkGeometry(FrontierPauseLayout layout, int width, int height, int iconHeight) {
        check(layout.left() >= 0 && layout.left() + FrontierPauseLayout.WIDTH <= width, "column within width");
        check(layout.header() >= 44 && layout.header() + Math.ceil(9 * FrontierPauseLayout.TEXT_SCALE) < layout.rowY(0),
                "title and action do not overlap");
        check(layout.rowHeight() >= 9 * FrontierPauseLayout.TEXT_SCALE, "button rectangle contains its full 9-logical-pixel label");
        for (int row = 0; row < layout.rows(); row++) {
            int nextTop = row + 1 == layout.rows() ? layout.iconY() : layout.rowY(row + 1);
            check(layout.rowY(row) + layout.rowHeight() < nextTop, "each native mouse/focus region is distinct");
        }
        check(layout.iconY() + iconHeight <= height - 6, "icons inside viewport with a bottom gap");
    }

    private static void reverseWhilePaused() {
        var t = new MenuTravel();
        long start = -5_000_000_000L; // A relative clock may start before zero.
        t.aim(true, start, false);
        check(t.light(start) == 0 && !t.leaving(start), "enter starts dark without blocking the menu");
        long halfway = start + MenuTravel.OPEN_NS / 2;
        check(t.light(halfway) == .5f && MenuTravel.lift(t.light(halfway)) == 2, "half open");
        t.aim(false, halfway, false);
        check(t.light(halfway) == .5f && t.leaving(halfway), "close without snapping; guard the next click");
        long quarter = halfway + MenuTravel.CLOSE_NS / 4;
        float light = t.light(quarter);
        check(light > .1f && light < .25f, "a shorter return from half-open");
        t.aim(true, quarter, false);
        check(t.light(quarter) == light && !t.leaving(quarter), "reverse in-place without stale guard");
        long end = quarter + MenuTravel.OPEN_NS;
        check(t.light(end) == 1 && MenuTravel.lift(t.light(end)) == 0, "crisp rest");
        t.aim(false, end, false);
        end += MenuTravel.CLOSE_NS;
        check(t.light(end) == 0 && !t.leaving(end), "nothing delayed past exit");
        for (int i = 0; i < 100; ++i) {
            long frame = end + i * 5_000_000L;
            float before = t.light(frame);
            t.aim((i & 1) == 0, frame, false);
            check(t.light(frame) == before, "fast Esc reverses from its exact level");
        }
        end += 600_000_000L;
        t.aim(true, end, true);
        check(t.light(end) == 1, "reduced motion opens immediately");
        t.aim(false, end + 1, true);
        check(t.light(end + 1) == 0 && !t.leaving(end + 1), "reduced motion closes immediately");
        check(MenuTravel.ink(0x941b1414, .5f) == 0x4a1b1414, "do not change hue");
        check(MenuTravel.nudge(0, true) == 0 && MenuTravel.nudge(0, false) == 3
                && MenuTravel.nudge(MenuTravel.PAGE_NS, false) == 0, "tab offset follows its own clock");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
