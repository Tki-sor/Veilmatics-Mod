package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactorySpace.Rect;

/// One instrument in three states. Glancing is transparent to clicks. Pinning
/// adds a single socket key. Only opening that key projects the actual ports.
/// A framing change or a new obstacle always wins over hover stability.
record InspectorLayout(int x, int y, Rect label, Rect toggle, Pin[] faces, Rect[] keys) {
    static final int NONE = -1, SWITCH = -2, PANEL = -3;
    static final Pin[] CLOSED = {};
    private static final Rect[] EMPTY = {};
    private static final int SWITCH_SIZE = 17;
    private static final int[] SIZES = {15, 13, 11};

    record Pin(int x, int y, int side, boolean front) {}

    int at(double mx, double my) {
        if (toggle == null) return NONE;
        if (toggle.hits(mx, my)) return SWITCH;
        if (label.hits(mx, my)) return PANEL;
        for (int i = 0; i < keys.length; ++i) if (keys[i].hits(mx, my)) return i;
        return NONE;
    }

    /// Reserve every painted control, or none. This lets route labels and the
    /// animated tracing layer use the same exclusions as the click resolver.
    static InspectorLayout arrange(FactorySpace area, int x, int y, int radius,
            int width, int lines, boolean selected, Pin[] faces,
            InspectorLayout last, double mx, double my) {
        boolean steady = last != null && Math.abs(x - last.x) <= 6 && Math.abs(y - last.y) <= 6
                && selected && last.toggle != null;
        int over = steady ? last.at(mx, my) : NONE;
        int h = Math.max(lines, 1) * 11 + 6;
        // Reserve the hovered socket before projecting the caption. A one-pixel
        // camera movement must not slide a new label under a pressed pointer.
        int keep = over >= 0 && over < faces.length && last.faces[over].side == faces[over].side
                && area.free(last.keys[over]) ? over : NONE;
        int start = area.mark();
        if (keep != NONE) area.reserve(last.keys[keep]);
        Rect label = over == PANEL || over == SWITCH ? steadyLabel(area, last, over, h, mx, my) : null;
        if (label == null) label = card(area, x, y, radius, width, h, selected);
        if (keep != NONE) {
            area.rollback(start);
            if (label == null) {
                keep = NONE;
                label = card(area, x, y, radius, width, h, selected);
            }
        }
        if (label == null) return null;
        Rect toggle = !selected ? null : new Rect(label.right()-SWITCH_SIZE, label.y(), SWITCH_SIZE, SWITCH_SIZE);
        area.reserve(label);
        if (!selected || faces.length == 0) return new InspectorLayout(x,y,label,toggle,CLOSED,EMPTY);

        Rect[] keys = new Rect[faces.length];
        int mark = area.mark();
        for (;;) {
            if (keep != NONE) area.reserve(keys[keep] = last.keys[keep]);
            int first = area.mark();
            for (int size : SIZES) {
                if (place(area,x,y,radius,faces,keys,size,keep))
                    return new InspectorLayout(x,y,label,toggle,faces,keys);
                area.rollback(first);
            }
            if (keep == NONE) break;
            area.rollback(mark);
            keep = NONE;
        }
        return new InspectorLayout(x,y,label,toggle,CLOSED,EMPTY);
    }

    /// A new batch can add a product or power line while the pointer is on
    /// the instrument. Grow away from the cursor; never trade switch and body.
    private static Rect steadyLabel(FactorySpace area, InspectorLayout last, int over,
                                    int height, double mx, double my) {
        var old = last.label;
        if (old.h() == height && area.free(old)) return old;
        if (old.w() == SWITCH_SIZE) return null;
        int cursor = (int) Math.floor(my);
        int top = Math.min(old.y(), cursor);
        top = Math.max(top, cursor-height+1);
        if (over == PANEL && mx >= last.toggle.x() && cursor < top+SWITCH_SIZE)
            top = cursor-SWITCH_SIZE;
        var candidate = new Rect(old.x(),top,old.w(),height);
        if (!candidate.hits(mx,my) || (over == SWITCH) != (mx >= last.toggle.x() && cursor < top+SWITCH_SIZE)) return null;
        return area.free(candidate) ? candidate : null;
    }

    private static Rect card(FactorySpace area, int x, int y, int radius, int width, int h, boolean selected) {
        int gap = Math.min(54, radius + 5);
        int wanted = Math.clamp(width, 48, 185);
        for (int w = wanted; ; w = Math.max(48, w - 24)) {
            Rect label = area.place(x,y,w,h,gap);
            if (label != null) return label;
            if (w <= 48) break;
        }
        // On a fully populated 320x180 HUD, preserve the key even if the
        // name has to collapse to an on-demand instrument.
        if (selected) {
            var small = area.place(x,y,SWITCH_SIZE,SWITCH_SIZE,8);
            if (small != null) return small;
        }
        return null;
    }

    private static boolean place(FactorySpace area, int x, int y, int radius,
            Pin[] pins, Rect[] keys, int size, int keep) {
        // Finish visible faces before routing hidden ones around the silhouette.
        for (int layer = 0; layer < 2; layer++) for (int i = 0; i < pins.length; ++i) {
            var p = pins[i];
            if (i == keep || p.front != (layer == 0)) continue;
            int rank = 0, total = 0;
            for (int j = 0; j < pins.length; ++j) {
                if (pins[j].side != p.side) continue;
                if (j < i) rank++;
                total++;
            }
            // Shared faces fan tangentially, never force a single binding.
            // Keep a centred first row and add at most three keys to a row.
            int row = rank/3, count = Math.min(3, total-row*3);
            int tangent = ((rank%3)*2 - count + 1) * (size+2) / 2;
            int dx = p.x-x, dy = p.y-y;
            if (dx == 0 && dy == 0) dx = (p.side & 1) == 0 ? -1 : 1;
            int span = Math.max(Math.abs(dx), Math.abs(dy));
            int rear = Math.max(size+1, (2*radius+1)/3+3);
            int reach = Math.max(span, p.front ? size/2+3 : rear) + row*(size+2);
            int px = x + dx*reach/span, py = y + dy*reach/span;
            if (Math.abs(dx) > Math.abs(dy)) py += tangent;
            else px += tangent;
            var key = new Rect(px-size/2, py-size/2, size, size);
            // At an edge, seek the real face before drifting to the far side
            // of a toolbar. The nominal fan is only a tie-breaker, not a port.
            if (!area.free(key)) key = area.place(p.x+(px-p.x)/3,p.y+(py-p.y)/3,size,size,0);
            if (key == null) return false;
            area.reserve(keys[i] = key);
        }
        return true;
    }
}
