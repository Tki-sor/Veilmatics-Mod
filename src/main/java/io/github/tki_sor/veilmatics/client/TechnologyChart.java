package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Drafting coordinates are presentation, never prerequisites. Keep the first working
/// line level, let power rise above it and material handling run underneath it.
/// Unfamiliar technologies take an empty berth to the right of their dependencies.
final class TechnologyChart {
    static final int PITCH = TechnologyLoom.PITCH, STEP = TechnologyLoom.STEP;
    record Node(Technology tech, ItemStack icon, int x, int y, String index) {
        String id() { return tech.id(); }
        int radius(double z) {
            // Taper the minimum at extreme zoom-out; when a tree grows a
            // hundred nodes even the largest shells must still fit the lattice.
            int base = 17 + 3 * Math.clamp(tech.rank(), 0, 2);
            int floor = Math.min(7 + tech.rank(), Math.max(2, (int)(z * 27)));
            return Math.clamp((int)Math.round(z*base),floor,42);
        }
        boolean matches(String query) { return query.isEmpty() || index.contains(query); }
    }
    record Wire(Node from, Node to, int channel, int bypass, int rail, int inlet,
                boolean junction, boolean tap, boolean split) {}
    record Point(double x, double y) {}

    record Track(Wire route, int ink) {}

    private final List<Track> paintOrder = new ArrayList<>();
    private final Map<String, Node> index = new LinkedHashMap<>();
    private final List<Wire> wires = new ArrayList<>();
    private final Set<String> before = new LinkedHashSet<>(), after = new LinkedHashSet<>();
    private final Map<String, List<Node>> topics = new LinkedHashMap<>();
    private final Map<String, List<String>> dependents = new HashMap<>();
    private final List<Node> nodes;
    final int xMax, yMax;

    TechnologyChart() {
        var columns = new HashMap<Integer, BitSet>();
        int right = 0, bottom = 0;
        for (var tech : TechTree.all()) {
            int layer = tech.column();
            for (String id : tech.prerequisites()) {
                var parent = index.get(id);
                layer = Math.max(layer, parent.x / PITCH + 1);
                dependents.computeIfAbsent(id, k -> new ArrayList<>()).add(tech.id());
            }
            var taken = columns.computeIfAbsent(layer, k -> new BitSet());
            int lane = taken.nextClearBit(tech.lane());
            taken.set(lane);
            ItemStack icon = tech.unlocks().isEmpty()
                    ? tech.costs().isEmpty() ? Items.SPYGLASS.getDefaultInstance() : tech.costs().getFirst().item().getDefaultInstance()
                    : tech.unlocks().getFirst().getDefaultInstance();
            var terms = new StringBuilder(tech.id()).append(' ').append(tech.title().getString())
                    .append(' ').append(Technology.fieldTitle(tech.field()).getString());
            for (var item : tech.unlocks()) terms.append(' ').append(item.getDefaultInstance().getHoverName().getString());
            var node = new Node(tech, icon, layer * PITCH, lane * STEP, terms.toString().toLowerCase(Locale.ROOT));
            index.put(tech.id(), node);
            topics.computeIfAbsent(tech.field(), k -> new ArrayList<>()).add(node);
            right = Math.max(right, node.x);
            bottom = Math.max(bottom, node.y);
        }
        nodes = List.copyOf(index.values());
        xMax = right;
        yMax = bottom;
        var pins = new ArrayList<TechnologyLoom.Pin>(nodes.size());
        for (var node : nodes)
            pins.add(new TechnologyLoom.Pin(node.id(), node.x, node.y, node.tech.prerequisites()));
        for (var path : TechnologyLoom.weave(pins))
            wires.add(new Wire(index.get(path.source()), index.get(path.destination()), path.channel(),
                    path.bypass(), path.rail(), path.inlet(), path.junction(), path.tap(), path.split()));
    }

    void select(String id) {
        before.clear();
        after.clear();
        expand(id, before, true);
        expand(id, after, false);
        paintOrder.clear();
        for (var wire : wires) {
            int ink = id.equals(wire.to.id()) || before.contains(wire.to.id()) ? 2
                    : id.equals(wire.from.id()) || after.contains(wire.from.id()) ? 1 : 0;
            paintOrder.add(new Track(wire, ink));
        }
        // Sort only on selection, never while the player is dragging. Keep the
        // physical branch order inside a pass so its clearance stays stable.
        paintOrder.sort(java.util.Comparator.comparingInt(Track::ink));
    }

    private void expand(String id, Set<String> result, boolean upstream) {
        var queue = new ArrayDeque<String>();
        queue.add(id);
        while (!queue.isEmpty()) {
            var next = queue.removeFirst();
            var node = index.get(next);
            if (node == null) continue;
            List<String> links = upstream ? node.tech.prerequisites() : dependents.getOrDefault(next, List.of());
            for (var link : links) if (result.add(link)) queue.addLast(link);
        }
    }

    Node find(String id) { return index.get(id); }
    List<Node> nodes() { return nodes; }
    List<Node> topic(String key) { return topics.getOrDefault(key, List.of()); }
    List<Track> paintOrder() { return paintOrder; }
    boolean before(String id) { return before.contains(id); }
    boolean after(String id) { return after.contains(id); }

    static final class Viewport {
        double x, y, z, targetX, targetY, targetZoom;
        int left, top, width, height;
        private int maxX, maxY;
        private double minZoom;

        void bounds(int left, int top, int width, int height, int maxX, int maxY) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
            this.maxX = maxX;
            this.maxY = maxY;
            minZoom = Math.min(.42, overview());
            limit();
        }

        double overview() {
            return Math.min(1.32, Math.min((width - 12.0) / (maxX + 96.0), (height - 10.0) / (maxY + 96.0)));
        }

        void set(double x, double y, double z, boolean immediate) {
            targetX = x;
            targetY = y;
            targetZoom = z;
            limit();
            if (immediate) tick(1);
        }

        void fit(boolean now) { manual=true; set(maxX * .5, maxY * .5 + 6, overview(), now); }

        // A stage, not a contact sheet: show several branches at a readable
        // size. The available GUI pixels already include the user's scale.
        double startingZoom() {
            double room = Math.min(width / 410.,height / 345.);
            return Math.max(overview(),Math.clamp(.58+room*.17,.65,.75));
        }

        boolean manual;

        void begin(Node n, List<Node> ready) {
            double scale=startingZoom();
            int y0=n.y, y1=n.y;
            for (var other:ready) {
                if (Math.abs(other.x-n.x)*scale > width*.73) continue;
                if (Math.abs(other.y-n.y)*scale > height-70) continue;
                y0=Math.min(y0,other.y);
                y1=Math.max(y1,other.y);
            }
            // Keep the selected node on screen even when the remaining
            // unlocked branches are a long way away from one another.
            double limit=Math.max(0,height*.5/scale-48);
            double center=Math.clamp((y0+y1)*.5, n.y-limit, n.y+limit);
            // On a new chart, keep the first row whole rather than showing
            // half an icon above and half another below the viewport.
            if (y0==0 && y1>2*limit && n.y<=2*limit) center=limit;
            follow(n.x,center,scale,true);
        }

        void show(Node n) {
            follow(n.x,n.y,Math.max(targetZoom,startingZoom()),false);
        }

        void reveal(Node n) {
            int r=Math.max(n.radius(z)+5, (int)Math.ceil(43*z));
            double dx=screenX(n.x), dy=screenY(n.y);
            if (dx>=left+r && dx<=left+width-r && dy>=top+r && dy<=top+height-r-11) return;
            show(n);
        }

        void frame(List<Node> nodes) {
            if (nodes.isEmpty()) return;
            int x0 = maxX, x1 = 0, y0 = maxY, y1 = 0;
            for (var node : nodes) {
                x0 = Math.min(x0, node.x);
                x1 = Math.max(x1, node.x);
                y0 = Math.min(y0, node.y);
                y1 = Math.max(y1, node.y);
            }
            double fit = Math.min((width - 12.0) / (x1 - x0 + 120), (height - 16.0) / (y1 - y0 + 100));
            follow((x0+x1)*.5,(y0+y1)*.5, Math.min(Math.max(startingZoom(),z), fit), false);
        }

        private void follow(double u, double v, double scale, boolean immediate) {
            double marginX=Math.min(maxX*.5,Math.max(0,width*.5/scale-47));
            double marginY=Math.min(maxY*.5,Math.max(0,height*.5/scale-45));
            set(Math.clamp(u,marginX,maxX-marginX),
                    Math.clamp(v,marginY,maxY-marginY)+5,scale,immediate);
        }

        void stop() {
            if (z>0) set(x,y,z,true);
        }

        int centerX() { return left + width/2; }
        int centerY() { return top + height/2; }
        int screenX(double worldX) { return centerX() + (int)Math.round((worldX - x) * z); }
        int screenY(double worldY) { return centerY() + (int)Math.round((worldY - y) * z); }
        boolean contains(double u, double v) { return u >= left && u < left + width && v >= top && v < top + height; }

        void pan(double dx, double dy) { manual=true; set(x - dx / z, y - dy / z, z, true); }

        void zoom(double u, double v, double notches) {
            manual = true;
            double aim = Math.clamp(targetZoom * Math.pow(1.19, notches), minZoom, 2.15);
            // Anchor in actual displayed coordinates, not the previous animation target.
            set(x + (u-centerX()) * (1/z - 1/aim), y + (v-centerY()) * (1/z - 1/aim), aim, false);
        }

        void tick(double blend) {
            if (z <= 0 || blend >= .999) {
                x = targetX;
                y = targetY;
                z = targetZoom;
            } else {
                double scale = z * (1 - blend) + targetZoom * blend;
                // Interpolate screen-space translations; cursor-anchored zoom stays fixed.
                x = (x*z*(1-blend) + targetX*targetZoom*blend) / scale;
                y = (y*z*(1-blend) + targetY*targetZoom*blend) / scale;
                z = scale;
            }
        }

        private void limit() {
            targetZoom = Math.clamp(targetZoom, minZoom, 2.15);
            // Allow enough overscan for cursor zoom without letting a pan
            // strand the chart off the page. Centre any fully visible axis.
            targetX = bounded(targetX,width,maxX,47);
            targetY = bounded(targetY-5,height,maxY,44)+5;
        }

        private double bounded(double value, int pixels, int end,int border) {
            if ((end+2.*border)*targetZoom <= pixels) return end*.5;
            double margin = Math.min(end*.5, pixels*.35/targetZoom - border);
            return Math.clamp(value,margin,end-margin);
        }
    }
}
