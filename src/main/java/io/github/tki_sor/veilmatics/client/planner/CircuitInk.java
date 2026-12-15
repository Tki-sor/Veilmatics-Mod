package io.github.tki_sor.veilmatics.client.planner;

import static io.github.tki_sor.veilmatics.client.planner.WorkshopBoard.*;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/// A process ribbon. A parcel occupies the upper run; the drum and the
/// lower run return in the opposite direction. Empty glass stays empty.
final class CircuitInk {
    private final WorkshopBoard board;
    private final GuiGraphicsExtractor g;
    private final int phase;

    CircuitInk(WorkshopBoard board, GuiGraphicsExtractor g, int phase) {
        this.board = board;
        this.g = g;
        this.phase = phase;
    }

    void belt(int x, int x1, int y, boolean fast, boolean feed) {
        if (x1 - x < 8) return;
        board.fill(g, x, y - 2, x1, y + 3, 0xff24333b);
        board.fill(g, x, y - 2, x1, y - 1, RIM);
        int advance = feed ? phase * (fast ? 2 : 1) : 0;
        for (int dx = advance & 7; x + dx < x1; dx += 8)
            board.fill(g, x + dx, y - 2, Math.min(x1, x + dx + 2), y, fast ? MINT : SILVER);
        for (int dx = (-advance) & 7; x + dx < x1; dx += 8)
            board.fill(g, x + dx, y + 2, Math.min(x1, x + dx + 2), y + 3, RIM);
        for (int side = 0; side < 2; side++) {
            int hub = side == 0 ? x : x1 - 3;
            board.fill(g, hub, y - 1, hub + 3, y + 2, 0xff754933);
            int tooth = (advance >>> 1) & 3;
            int px = hub + 1 + (tooth == 1 ? 1 : tooth == 3 ? -1 : 0);
            int py = y + (tooth == 0 ? -1 : tooth == 2 ? 1 : 0);
            board.fill(g, px, py, px + 1, py + 1, AMBER);
        }
    }

    void channel(int x, int y, int toX, int toY, int ink, boolean active) {
        boolean vertical = x == toX;
        int distance = vertical ? toY - y : toX - x;
        int length = Math.abs(distance);
        if (length < 1) return;
        int direction = Integer.signum(distance);
        int origin = Math.min(0, distance);
        boolean water = ink == WATER_BLUE;
        if (water) {
            stroke(x, y, vertical, origin, origin + length, -2, 3, 0xff395560);
            stroke(x, y, vertical, origin, origin + length, -1, 2, active ? 0xff22536b : HULL);
            stroke(x, y, vertical, origin, origin + length, -2, -1, active ? 0xff79aebb : 0xff53717b);
        } else {
            stroke(x, y, vertical, origin, origin + length, 0, 1, active ? ink : STEEL);
        }
        if (!active) return;
        int period = water ? 16 : 11;
        for (int p = Math.floorMod(phase * direction, period); p < length; p += period)
            stroke(x, y, vertical, origin + p, origin + Math.min(length, p + (water ? 5 : 2)),
                    0, 1, water ? 0xffbdf9ff : PAPER);
    }

    private void stroke(int x, int y, boolean vertical, int a, int b, int low, int high, int ink) {
        if (vertical) board.fill(g, x + low, y + a, x + high, y + b, ink);
        else board.fill(g, x + a, y + low, x + b, y + high, ink);
    }

    void arrow(int x, int y, int ink) {
        board.fill(g, x, y - 2, x + 1, y + 3, ink);
        board.fill(g, x + 1, y - 1, x + 2, y + 2, ink);
        board.fill(g, x + 2, y, x + 3, y + 1, ink);
    }
}
