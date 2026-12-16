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

    /// Vanilla renders separate benefit and harm rows from right to left.
    /// Reflow whole 24px frames, not glyphs: a third-party icon still receives
    /// the same 18px aperture and the same alpha/expiry animation.
    record Badges(Rect box, int columns, int benefits) {
        private static int rows(int count, int columns) {
            return (count + columns - 1) / columns;
        }

        static Badges fit(int width, boolean workshop, boolean jade, Rect last,
                          int padding, int good, int other) {
            if (good + other == 0) return null;
            int right = width - (workshop ? 30 : 0);
            // Jade is extracted after effects. Reserve a fixed reading width;
            // a wider box from the preceding frame can only increase the gap.
            int left = workshop ? 138 : 0;
            if (jade) left = Math.max(left, width / 2 + 64);
            int top = 1 + padding;
            if (last != null && last.y() < top + 75) left = Math.max(left,last.right()+2);
            int columns = Math.max(1,(right-left) / 25);
            int rows = rows(good,columns) + rows(other,columns);
            if (right-left < 25 || rows > 3) {
                // On a very narrow HUD, drop below the header before wrapping.
                right = width;
                top = Math.max(top, workshop || jade ? 30 : 1);
                if (last != null && last.y() < top + 75) top = Math.max(top,last.bottom()+2);
                columns = Math.max(1,(right - (workshop ? 116 : 0)) / 25);
                rows = rows(good,columns) + rows(other,columns);
            }
            int used = Math.min(columns,Math.max(good,other)) * 25;
            return new Badges(new Rect(right-used,top,used,rows*26-2),columns,rows(good,columns));
        }

        int x(int index) { return box.right() - (index % columns + 1) * 25; }

        int y(int index, boolean good) {
            return box.y() + ((good ? 0 : benefits) + index / columns) * 26;
        }
    }

    /// The lower route strip exists only after the first pin. Budget the
    /// tallest real detail row without asking stats() to measure itself here.
    static int noticeFloor(boolean workshop, boolean pinned, int meterHeight) {
        if (!workshop) return 51;
        return pinned ? Math.max(61, meterHeight + 2) + 29 : Math.max(60, meterHeight + 2);
    }

    /// A newly unlocked recipe or advancement can stay in its native queue
    /// when its next slot would cover the guide. Never hold the first slot.
    static boolean waitForLane(Rect lane, Rect jade, Rect guide, Rect badges) {
        return lane.y < 30 || jade != null && jade.touches(lane, 2)
                || guide != null && guide.touches(lane, 2) || badges != null && badges.touches(lane, 2);
    }

    /// Real (not queued) vanilla unlocks occupy a single right-hand column.
    /// Keep it below the close button, Jade and the optional task card when it
    /// fits. On a packed screen prefer the header and meters over the card.
    static Rect notifications(int width, int height, int span, int stack, boolean workshop,
                              int bottom, Rect jade, Rect guide) {
        return notifications(width,height,span,stack,workshop,bottom,jade,guide,null);
    }

    static Rect notifications(int width, int height, int span, int stack, boolean workshop,
                              int bottom, Rect jade, Rect guide, Rect badges) {
        int left = width - span;
        int y = workshop ? 30 : 0;
        if (badges != null && badges.touches(left,y,span,stack,2)) y = badges.bottom()+2;
        if (jade != null && jade.touches(left, y, span, stack, 2)) y = jade.bottom() + 2;
        int safe = Math.max(0, height - bottom - stack);
        if (guide != null && guide.touches(left, y, span, stack, 2) && guide.bottom() + 2 <= safe) {
            y = guide.bottom() + 2;
            if (jade != null && jade.touches(left, y, span, stack, 2)) y = jade.bottom() + 2;
        }
        return new Rect(left, Math.min(y, safe), span, stack);
    }

    /// Use a conservative fallback only for versions without a live callback.
    /// The player's actual identification box can be anywhere on the screen.
    record Header(int width, boolean jade, Focus focus, Rect measured, Rect badges) {
        Header(int width, boolean jade, Focus focus, Rect measured) { this(width,jade,focus,measured,null); }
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
            if (badges != null && badges.touches(guideX,y,width-guideX,51,2)) y = badges.bottom()+2;
            return guideX < width && focus != null && focus.meets(guideX, y, width, 18)
                    ? focus.below(y, 18) : y;
        }

        boolean clearCaption(int x, int y, int w) {
            return focus == null || !focus.meets(x, y, x + w, 18);
        }
        int limit(int y, int guideX) {
            return limit(y, guideX, 51);
        }
        int limit(int y, int guideX, int guideHeight) {
            int limit = width - 34;
            if (badges != null && badges.touches(4,y,width-4,18,2)) limit = Math.min(limit,badges.x()-2);
            if (covers(4,y,width-4,18)) limit = Math.min(limit, left()-2);
            int guideY = guideY(guideX);
            if (guideX < width && y+18 > guideY-2 && y < guideY+guideHeight+2) limit = Math.min(limit,guideX-3);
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

    int mark() { return blocked.size(); }

    void rollback(int mark) {
        while (blocked.size() > mark) blocked.removeLast();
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
            // The horizontal score decreases towards centre on either side.
            // Start at its minimum (or the protected gap), jumping all the way
            // out of each overlapping interval. Scan again only if a jump can
            // have touched an earlier obstacle. No temporary interval lists.
            int west = dy < gap ? x - gap - w : x - w / 2;
            int east = dy < gap ? x + gap : west;
            int right = width - MARGIN - w;
            west = Math.min(west, right);
            east = Math.max(east, MARGIN);
            boolean moved = true;
            while (moved && (west >= MARGIN || east <= right)) {
                moved = false;
                for (int i = 0; i < blocked.size(); i++) {
                    Rect other = blocked.get(i);
                    if (top >= other.bottom() + PAD || top + h + PAD <= other.y) continue;
                    int lo = other.x - w - PAD, hi = other.right() + PAD;
                    if (west > lo && west < hi) {
                        west = lo;
                        moved = i > 0;
                    }
                    if (east > lo && east < hi) {
                        east = hi;
                        moved = i > 0;
                    }
                }
            }
            int left = west;
            if (east <= right) {
                if (west < MARGIN) left = east;
                else if (east != west) {
                    long a = penalty(x, west, w), b = penalty(x, east, w);
                    if (b < a || b == a && preferred(x, east, west, w, gap, options)) left = east;
                }
            }
            if (left < MARGIN) continue;
            long score = row + penalty(x, left, w);
            if (score >= best) continue;
            if (score == floor) return new Rect(left, top, w, h);
            best = score;
            bx = left;
            by = top;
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

    private static long penalty(int x, int left, int width) {
        int dx = distance(x, left, width);
        return (long) dx * dx + Math.abs(x - left - width / 2);
    }

    /// Keep the original tie-break (near edge, far edge, centre, viewport,
    /// then obstacle edges in insertion order). Relevant only for a tie.
    private boolean preferred(int x, int east, int west, int w, int gap, int options) {
        for (int i = 0; i < options; i++) {
            int edge = candidate(i, true, x, w, gap, width);
            if (edge == east || edge == west) return edge == east;
        }
        return false;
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
