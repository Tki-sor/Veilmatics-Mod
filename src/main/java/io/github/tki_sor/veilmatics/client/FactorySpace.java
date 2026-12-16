package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;

/// Screen space for world-bound callouts. All rectangles are half-open, in GUI
/// units, never framebuffer pixels. Anchors may lie in an excluded band: only the
/// unobscured portion of their leader line should be drawn.
final class FactorySpace {
    record Rect(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        boolean hits(double px, double py) {
            return x <= px && px < right() && y <= py && py < bottom();
        }
        boolean touches(int left, int top, int width, int height, int pad) {
            return left < right() + pad && left + width + pad > x
                    && top < bottom() + pad && top + height + pad > y;
        }
        boolean touches(Rect other, int pad) {
            return touches(other.x, other.y, other.w, other.h, pad);
        }
    }

    /// The equipment itself is not text. Give its projected shell a small
    /// breathing space when the user pans it under the normal guide or rail.
    /// Never displace a button, which would move its hit target under the cursor.
    record Focus(int x, int y, int radius, int height) {
        boolean meets(int left, int top, int right, int h) {
            return x + radius >= left && x - radius < right
                    && y + radius >= top && y - radius < top + h;
        }

        int below(int original, int h) {
            int next = y + radius + 3;
            // Below the equipment only if the build tray and hotbar remain clear.
            return next >= original && next + h <= height - 91 ? next : original;
        }
    }

    /// A moving tooltip can grow from either side. Reserve the current and
    /// destination rectangles, rounded outwards, in the same logical viewport.
    static Rect swept(int width, int height, float x, float y, float right, float bottom,
                      float nx, float ny, float nr, float nb) {
        if (!(right > x && bottom > y) || !Float.isFinite(x + y + right + bottom)) return null;
        if (nr > nx && nb > ny && Float.isFinite(nx + ny + nr + nb)) {
            x = Math.min(x, nx);
            y = Math.min(y, ny);
            right = Math.max(right, nr);
            bottom = Math.max(bottom, nb);
        }
        int l = Math.max(0, (int)Math.floor(x)), t = Math.max(0, (int)Math.floor(y));
        int r = Math.min(width, (int)Math.ceil(right)), b = Math.min(height, (int)Math.ceil(bottom));
        return l < r && t < b ? new Rect(l,t,r-l,b-t) : null;
    }

    /// Use a conservative fallback only for versions without a live callback.
    /// The player's actual identification box can be anywhere on the screen.
    record Header(int width, boolean jade, Focus focus, Rect measured) {
        Header(int width, boolean jade, Focus focus) { this(width, jade, focus, null); }
        Header(int width, boolean jade) { this(width, jade, null); }
        int span() { return measured != null ? measured.w : Math.max(0, Math.min(220, width - 112)); }
        int left() { return measured != null ? measured.x : (width - span()) / 2; }
        int right() { return left() + span(); }
        int shelf() { return measured != null ? Math.max(30,measured.bottom()+2) : jade ? 60 : 30; }
        boolean covers(int x, int y, int w, int h) {
            return measured != null ? measured.touches(x, y, w, h, 2)
                    : jade && x < right()+2 && x+w+2 > left() && y < 60;
        }
        int guideY(int guideX) {
            int y = covers(guideX,30,width-guideX,51) ? shelf() : 30;
            return guideX < width && focus != null && focus.meets(guideX, y, width, 18)
                    ? focus.below(y, 18) : y;
        }

        boolean clearCaption(int x, int y, int w) {
            return focus == null || !focus.meets(x, y, x + w, 18);
        }
        int limit(int y, int guideX) {
            int limit = width - 34;
            if (covers(4,y,width-4,18)) limit = Math.min(limit, left()-2);
            int guideY = guideY(guideX);
            if (guideX < width && y+18 > guideY-2 && y < guideY+53) limit = Math.min(limit,guideX-3);
            return limit;
        }
        boolean narrow() { return jade && left() < 140 && (measured == null || measured.y < 53); }
        int first(boolean planning) {
            int y = planning ? 53 : 30;
            if (narrow()) y = Math.max(y,shelf());
            int h = narrow() && planning ? 37 : 18;
            return focus != null && focus.meets(4, y, Math.min(190, width/2 + 24), h)
                    ? focus.below(y, h) : y;
        }
    }

    private static final int MARGIN = 3, PAD = 2;
    private final int width, height;
    private final List<Rect> blocked = new ArrayList<>(20);

    FactorySpace(int width, int height) {
        this.width = width;
        this.height = height;
    }

    void reserve(int x, int y, int w, int h) {
        if (w > 0 && h > 0) reserve(new Rect(x, y, w, h));
    }

    void reserve(Rect rect) {
        if (rect.right() > 0 && rect.bottom() > 0 && rect.x < width && rect.y < height) blocked.add(rect);
    }

    boolean visible(int x, int y) {
        if (x < 0 || x >= width || y < 0 || y >= height) return false;
        for (int i = 0; i < blocked.size(); i++) if (blocked.get(i).hits(x, y)) return false;
        return true;
    }

    /// Drop a moving pip whole when any part would paint over protected text.
    /// This path runs for each trace point and must not allocate rectangles.
    boolean clear(int left, int top, int right, int bottom) {
        if (left < 0 || top < 0 || right > width || bottom > height || right <= left || bottom <= top) return false;
        for (int i = 0; i < blocked.size(); i++) {
            if (blocked.get(i).touches(left, top, right-left, bottom-top, 0)) return false;
        }
        return true;
    }

    boolean free(Rect rect) {
        if (rect.x < MARGIN || rect.y < MARGIN || rect.right() > width - MARGIN
                || rect.bottom() > height - MARGIN) return false;
        for (int i = 0; i < blocked.size(); i++) if (blocked.get(i).touches(rect, PAD)) return false;
        return true;
    }

    /// Project onto candidate edges rather than stepping in pixels. Sliding any free
    /// rectangle towards the anchor must stop at a screen edge, another box or the
    /// protected target. Keeping those edges in the candidate set preserves narrow
    /// gaps such as the one above a 320x240 planning toolbar.
    Rect place(int x, int y, int w, int h, int gap) {
        if (w < 1 || h < 1 || width < w + 2*MARGIN || height < h + 2*MARGIN) return null;
        x = Math.clamp(x, 0, width-1);
        y = Math.clamp(y, 0, height-1);
        int options = 5 + 2*blocked.size();
        int bx = -1, by = -1;
        long best = Long.MAX_VALUE;
        // On the chosen axis a label has to clear the cursor by at least
        // gap. Its centre is another half-label away. Those two distances
        // bound the score independently of the occupied HUD rectangles.
        long closest = (long)gap * gap + gap;
        long floor = gap > 0 ? closest + Math.min(w, h)/2 : 0;
        for (int j = 0; j < options; j++) {
            int top = candidate(j, false, y, h, gap, height);
            if (top < MARGIN || top + h > height - MARGIN) continue;
            int dy = distance(y, top, h);
            long row = (long)dy * dy + Math.abs(y - top - h/2);
            long rowFloor = row + (dy < gap ? closest + w/2 : 0);
            if (rowFloor >= best) continue;
            int west = MARGIN, east = width - MARGIN - w;
            for (int i = 0; i < options; i++) {
                int left = candidate(i, true, x, w, gap, width);
                if (left < west || left > east) continue;
                int dx = distance(x, left, w);
                if (dx < gap && dy < gap) continue;
                long score = row + (long)dx * dx + Math.abs(x - left - w/2);
                if (score >= best) continue;
                int k = 0;
                while (k < blocked.size() && !blocked.get(k).touches(left, top, w, h, PAD)) k++;
                if (k == blocked.size()) {
                    if (score == floor) return new Rect(left, top, w, h);
                    best = score;
                    bx = left;
                    by = top;
                    if (score == rowFloor) break;
                } else {
                    // If the obstacle runs to a screen edge, the entire
                    // strip behind it is unavailable on this row.
                    Rect obstacle = blocked.get(k);
                    if (west + w + PAD > obstacle.x) west = obstacle.right() + PAD;
                    if (east < obstacle.right() + PAD) east = obstacle.x - w - PAD;
                    if (west > east) break;
                }
            }
        }
        return bx < 0 ? null : new Rect(bx, by, w, h);
    }

    /// A temporary exclusion keeps an expanded name off the machine. Network
    /// flow marks must still be able to cross it once the text has been placed.
    Rect detail(int mouseX, int mouseY, int w, int h, int x, int y, int clearance) {
        blocked.add(new Rect(x-clearance, y-clearance, 2*clearance+1, 2*clearance+1));
        try {
            return place(mouseX, mouseY, w, h, 4);
        } finally {
            blocked.removeLast();
        }
    }

    /// A displaced legend may lie beyond another machine. Crossing that machine
    /// on the way to one of the rows must not replace the destination mid-gesture.
    /// This only defers a hover change; no world click is intercepted here.
    static final class Approach {
        private double lastX = Double.NaN, lastY = Double.NaN;
        private int hold;

        boolean heading(Legend panel, double x, double y) {
            double fromX = lastX, fromY = lastY;
            lastX = x;
            lastY = y;
            if (panel == null || !Double.isFinite(fromX) || panel.rect.hits(x, y)
                    || panel.rect.hits(fromX, fromY)) {
                hold = 0;
                return false;
            }
            double dx = x - fromX, dy = y - fromY;
            if (dx * dx + dy * dy < .04) {
                if (hold == 0) return false;
                --hold;
                return true;
            }
            hold = 0;
            Rect r = panel.rect;
            if (x < r.x && dx <= 0 || x >= r.right() && dx >= 0
                    || y < r.y && dy <= 0 || y >= r.bottom() && dy >= 0) return false;
            // Intersect the direction ray with the near edges, allowing a few GUI
            // units of hand jitter. A turn away or two idle ticks releases it.
            double tx = x < r.x ? (r.x - x) / dx : x >= r.right() ? (r.right() - x) / dx : 0;
            double ty = y < r.y ? (r.y - y) / dy : y >= r.bottom() ? (r.bottom() - y) / dy : 0;
            double at = Math.max(tx, ty);
            double aimX = x + dx * at, aimY = y + dy * at;
            if (aimX < r.x-4 || aimX > r.right()+4 || aimY < r.y-4 || aimY > r.bottom()+4) return false;
            hold = 2;
            return true;
        }
    }

    /// Try a narrow single post before folding the same six rows side-by-side
    /// above the build controls. Never put an invisible button under a visible HUD.
    record Legend(Rect rect, int rows, int columnWidth, int rowHeight, int roles) {
        int at(double x, double y) {
            if (!rect.hits(x, y)) return -1;
            int column = (int)(x-rect.x) / columnWidth;
            int row = (int)(y-rect.y) / rowHeight;
            int index = column*rows + row;
            return index < roles ? index : -1;
        }
        int x(int i) { return rect.x + i/rows * columnWidth; }
        int y(int i) { return rect.y + i%rows * rowHeight; }
    }

    Legend legend(int x, int y, int desiredWidth, int roles) {
        return legend(x, y, desiredWidth, roles, 12);
    }

    Legend legend(int x, int y, int desiredWidth, int roles, int clearance) {
        if (roles < 1) return null;
        clearance = Math.clamp(clearance, 12, 48);
        int maximum = Math.min(Math.max(54, width/3), 125);
        int full = Math.clamp(desiredWidth, 44, maximum);

        Legend best = null;
        long cost = Long.MAX_VALUE;
        for (int size = full; ; size = size > 68 ? 68 : 48) {
            for (int columns = 1; columns <= Math.min(3, roles); columns++) {
                int rows = Math.ceilDiv(roles, columns);
                int rowHeight = columns == 1 ? 14 : 13;
                var rect = place(x, y, size*columns, rows*rowHeight, clearance);
                if (rect == null) continue;
                int dx = distance(x, rect.x, rect.w), dy = distance(y, rect.y, rect.h);
                long score = (long)dx*dx + (long)dy*dy + 180L*(columns-1);
                if (score < cost) {
                    cost = score;
                    best = new Legend(rect, rows, size, rowHeight, roles);
                }
                if (cost <= (long)clearance * clearance) break;
            }
            if (best != null) return best;
            if (size <= 48) break;
        }
        if (clearance > 12) return legend(x,y,desiredWidth,roles,12);
        // At 320x180 the inspection rail and planning row leave only a 43-unit
        // aisle beside the hotbar. Keep every item clickable there instead of
        // hiding the panel or covering health. Hover expands the abbreviated name.
        var aisle = place(x, y, 42, roles * 12, 12);
        return aisle == null ? null : new Legend(aisle, roles, 42, 12, roles);
    }

    private int candidate(int index, boolean horizontal, int center, int size, int gap, int dimension) {
        return switch (index) {
            case 0 -> center + gap;
            case 1 -> center - gap - size;
            case 2 -> center - size/2;
            case 3 -> MARGIN;
            case 4 -> dimension - size - MARGIN;
            default -> {
                Rect r = blocked.get((index-5)/2);
                yield (index & 1) == 0 ? (horizontal ? r.right() : r.bottom()) + PAD
                        : (horizontal ? r.x : r.y) - PAD - size;
            }
        };
    }

    private static int distance(int p, int a, int n) {
        return Math.max(0, Math.max(a-p, p-(a+n)));
    }
}
