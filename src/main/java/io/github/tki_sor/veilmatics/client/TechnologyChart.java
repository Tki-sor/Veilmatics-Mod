package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import java.util.ArrayDeque;
import java.util.ArrayList;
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
    static final int PITCH = 108, STEP = 62;
    record Node(Technology tech, ItemStack icon, int x, int y, String index) {
        String id() { return tech.id(); }
        boolean matches(String query) { return query.isEmpty() || index.contains(query); }
    }
    record Wire(Node from, Node to, int channel, boolean underneath) {}
    record Point(double x, double y) {}
    private record Berth(int column, int lane) {}

    private final Map<String, Node> index = new LinkedHashMap<>();
    private final List<Wire> wires = new ArrayList<>();
    private final Set<String> before = new LinkedHashSet<>(), after = new LinkedHashSet<>();
    private final Map<String, List<Node>> topics = new LinkedHashMap<>();
    private final Map<String, List<String>> dependents = new HashMap<>();
    private final List<Node> nodes;
    final int xMax, yMax;

    TechnologyChart() {
        var berths = new LinkedHashMap<String, Berth>();
        int right = 0, bottom = 0;
        for (var tech : TechTree.all()) {
            int layer = 0;
            for (String id : tech.prerequisites()) {
                var parent = berths.get(id);
                if (parent != null) layer = Math.max(layer, parent.column + 1);
                dependents.computeIfAbsent(id, k -> new ArrayList<>()).add(tech.id());
            }
            var spot = berth(tech.id(), layer);
            while (berths.containsValue(spot)) spot = new Berth(spot.column, spot.lane + 1);
            berths.put(tech.id(), spot);
            ItemStack icon = tech.unlocks().isEmpty()
                    ? tech.costs().isEmpty() ? Items.SPYGLASS.getDefaultInstance() : tech.costs().getFirst().item().getDefaultInstance()
                    : tech.unlocks().getFirst().getDefaultInstance();
            var terms = new StringBuilder(tech.id()).append(' ').append(tech.title().getString())
                    .append(' ').append(Technology.fieldTitle(tech.field()).getString());
            for (var item : tech.unlocks()) terms.append(' ').append(item.getDefaultInstance().getHoverName().getString());
            var node = new Node(tech, icon, spot.column * PITCH, spot.lane * STEP, terms.toString().toLowerCase(Locale.ROOT));
            index.put(tech.id(), node);
            topics.computeIfAbsent(tech.field(), k -> new ArrayList<>()).add(node);
            right = Math.max(right, node.x);
            bottom = Math.max(bottom, node.y);
        }
        nodes = List.copyOf(index.values());
        xMax = right;
        yMax = bottom;
        for (var to : nodes) {
            int inlet = 0;
            for (var id : to.tech.prerequisites()) {
                var from = index.get(id);
                if (from == null) continue;
                // Bypass occupied cells on the long factory-return feed.
                boolean bypass = nodes.stream().anyMatch(n -> from.x < n.x && n.x < to.x && n.y == from.y);
                int channel = to.x - PITCH / 2 + (2 * inlet++ - to.tech.prerequisites().size() + 1) * 6;
                wires.add(new Wire(from, to, channel, bypass));
            }
        }
    }

    private static Berth berth(String id, int layer) {
        int lane = switch (id) {
            case "storage", "steam_bank", "recovery" -> 0;
            case "prospecting", "milling", "deep_mining" -> 1;
            case "electrolysis", "motors", "rolling", "bearings", "smelting" -> 2;
            case "substrates", "circuits", "assembly" -> 3;
            case "handling", "cranes", "ropeway", "freight" -> 4;
            case "resonance" -> 5;
            default -> 0;
        };
        int suggested = switch (id) {
            case "resonance" -> 0;
            case "cranes" -> 2;
            case "ropeway", "milling", "circuits" -> 3;
            case "recovery", "assembly", "smelting", "deep_mining", "freight" -> 4;
            default -> layer;
        };
        return new Berth(Math.max(layer, suggested), lane);
    }

    void select(String id) {
        before.clear();
        after.clear();
        expand(id, before, true);
        expand(id, after, false);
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
    List<Wire> wires() { return wires; }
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

        void fit(boolean now) { set(maxX * .5, maxY * .5 + 6, overview(), now); }

        void show(Node n) {
            set(n.x, n.y, Math.max(targetZoom, Math.min(1.26, overview() * 1.75)), false);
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
            set((x0+x1)*.5, (y0+y1)*.5, Math.min(1.38, fit), false);
        }

        int centerX() { return left + width/2; }
        int centerY() { return top + height/2; }
        int screenX(double worldX) { return centerX() + (int)Math.round((worldX - x) * z); }
        int screenY(double worldY) { return centerY() + (int)Math.round((worldY - y) * z); }
        boolean contains(double u, double v) { return u >= left && u < left + width && v >= top && v < top + height; }

        void pan(double dx, double dy) { set(x - dx / z, y - dy / z, z, true); }

        void zoom(double u, double v, double notches) {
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
            double roomX = width * .33 / targetZoom, roomY = height * .33 / targetZoom;
            targetX = Math.clamp(targetX, -roomX, maxX + roomX);
            targetY = Math.clamp(targetY, -roomY, maxY + roomY);
        }
    }
}
