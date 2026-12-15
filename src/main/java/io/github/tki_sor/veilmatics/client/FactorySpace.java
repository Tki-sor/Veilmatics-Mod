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
        for (int j = 0; j < options; j++) {
            int top = candidate(j, false, y, h, gap, height);
            if (top < MARGIN || top + h > height - MARGIN) continue;
            int dy = distance(y, top, h);
            if ((long) dy * dy > best) continue;
            for (int i = 0; i < options; i++) {
                int left = candidate(i, true, x, w, gap, width);
                if (left < MARGIN || left + w > width - MARGIN) continue;
                int dx = distance(x, left, w);
                if (dx < gap && dy < gap) continue;
                int offset = Math.abs(x - left - w/2) + Math.abs(y - top - h/2);
                long score = (long)dx*dx + (long)dy*dy + offset;
                if (score >= best) continue;
                int k = 0;
                while (k < blocked.size() && !blocked.get(k).touches(left, top, w, h, PAD)) k++;
                if (k == blocked.size()) {
                    best = score;
                    bx = left;
                    by = top;
                }
            }
        }
        return bx < 0 ? null : new Rect(bx, by, w, h);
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
