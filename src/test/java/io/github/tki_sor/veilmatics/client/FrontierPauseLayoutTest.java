package io.github.tki_sor.veilmatics.client;

/** Pause layout geometry, without Minecraft, modern text rendering or an actual mouse. */
public final class FrontierPauseLayoutTest {
    private FrontierPauseLayoutTest() {}

    public static void main(String[] args) {
        // UI scale 4 -> 5 previously crossed 324 logical pixels on this framebuffer.
        sweepScales(2560, 1500, 3, 6);
        sweepScales(2048, 1195, 3, 5);
        for (int rows : new int[]{6, 7}) {
            check(FrontierPauseLayout.fit(320, 240, rows, 60, 22) != null, "compact standard GUI should fit");
            check(FrontierPauseLayout.fit(225, 240, rows, 60, 22) == null, "narrow screens use native fallback");
            check(FrontierPauseLayout.fit(320, 180, rows, 60, 22) == null, "short screens use native fallback");
            check(FrontierPauseLayout.fit(320, 240, rows, 205, 22) == null, "unknown or oversized icon row stays native");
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
            int previousTextPixels = 0;
            int previousLampPixels = 0;
            for (int gui = first; gui <= last; gui++) {
                int logicalWidth = Math.ceilDiv(width, gui);
                int logicalHeight = Math.ceilDiv(height, gui);
                var layout = FrontierPauseLayout.fit(logicalWidth, logicalHeight, rows, 60, 22);
                check(layout != null, "normal scale " + gui + " must not fall back at viewport " + width + "×" + height);
                checkGeometry(layout, logicalWidth, logicalHeight, 22);
                int nextTextPixels = gui * FrontierPauseLayout.TEXT_SCALE;
                int nextLampPixels = gui * FrontierPauseLayout.LAMP_UNIT;
                check(nextTextPixels > previousTextPixels && nextLampPixels > previousLampPixels,
                        "physical display must increase with the Minecraft GUI scale");
                previousTextPixels = nextTextPixels;
                previousLampPixels = nextLampPixels;
            }
        }
    }

    private static void checkGeometry(FrontierPauseLayout layout, int width, int height, int iconHeight) {
        check(layout.left() >= 0 && layout.left() + FrontierPauseLayout.WIDTH <= width, "column within width");
        check(layout.header() >= 44 && layout.header() + 18 < layout.rowY(0), "title and action do not overlap");
        check(layout.rowHeight() >= 9 * FrontierPauseLayout.TEXT_SCALE, "button rectangle contains its full 9-logical-pixel label");
        for (int row = 0; row < layout.rows(); row++) {
            int nextTop = row + 1 == layout.rows() ? layout.iconY() : layout.rowY(row + 1);
            check(layout.rowY(row) + layout.rowHeight() < nextTop, "each native mouse/focus region is distinct");
        }
        check(layout.iconY() + iconHeight <= height - 6, "icons inside viewport with a bottom gap");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
