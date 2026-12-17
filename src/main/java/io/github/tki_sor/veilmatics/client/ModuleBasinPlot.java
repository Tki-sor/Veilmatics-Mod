package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.WaterSketch;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Kind;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Node;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Weather;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

/// A traced plan, not an x/z flood fill. Switches and overpasses belong to
/// individual passages; successive picks on the same stack cycle its members.
final class ModuleBasinPlot {
    static final int SIZE = 136;
    private static final int DIM = 0xff34515d, WATER = 0xff51cfe8, COPPER = 0xffffb362;
    private static final int WHITE = 0xffedf6ee, GREEN = 0xff6ce6ba, PLATE = 0xff11212b;
    private static final int EAST_WEST = LoomPart.bit(Direction.EAST) | LoomPart.bit(Direction.WEST);
    private final ModulePlanner planner;
    private final Report survey;
    private final WaterSketch graph;
    private final int[] cellU, cellV, u, v, arms;
    private final LoomPart[] lanes;
    private final List<BlockPos> points;
    private final int step;
    private int picked = -1;

    ModuleBasinPlot(ModulePlanner planner, Report survey, WaterSketch graph) {
        this.planner = planner;
        this.survey = survey;
        this.graph = graph;
        var turn = planner.turn();
        points = graph.nodes().stream().map(n -> survey.cells().get(n.slot()).offset(survey.span(),turn)).toList();
        int west = 0, east = 0, north = 0, south = 0;
        for (var p : points) {
            west = Math.min(west, p.getX());
            east = Math.max(east, p.getX());
            north = Math.min(north, p.getZ());
            south = Math.max(south, p.getZ());
        }
        step = Math.min(24, (SIZE-6) / (1 + Math.max(east-west,south-north)));
        int count = points.size();
        cellU = new int[count];
        cellV = new int[count];
        u = new int[count];
        v = new int[count];
        arms = new int[count];
        lanes = new LoomPart[count];
        for (int i = 0; i < count; i++) {
            var point = points.get(i);
            var node = graph.nodes().get(i);
            var ink = survey.cells().get(node.slot());
            u[i] = cellU[i] = (SIZE - step*(east+west))/2 + point.getX()*step;
            v[i] = cellV[i] = (SIZE - step*(south+north))/2 + point.getZ()*step;
            for (var face : Direction.values()) {
                if (((node.rest() | node.shift()) & LoomPart.bit(face)) != 0)
                    arms[i] |= LoomPart.bit(turn.rotate(face));
            }
            if (node.laneId() == 0) continue;
            for (var run : ink.runs()) {
                if (run.id() != node.laneId() || run.kind() != LoomPart.Kind.WATER) continue;
                var lane = run.rotate(turn);
                lanes[i] = lane;
                int dx = Math.round((lane.x()-8)*step/16.0f), dz = Math.round((lane.z()-8)*step/16.0f);
                // When only the height differs, offset across the route by at most a few
                // pixels. Without this separation the shafts sit on top of one another.
                boolean stacked = ink.runs().stream().anyMatch(other -> other.kind() == LoomPart.Kind.WATER
                        && other.x() == run.x() && other.z() == run.z() && other.y() != run.y());
                if (stacked) {
                    int gap = (lane.y()-8)/5 * Math.max(1,step/10);
                    // One pipe can have several budget nodes if fitted with check ports.
                    // Keep all its segments on the same physical anchor.
                    if ((lane.sides() & EAST_WEST) != 0)
                        dz += gap;
                    else dx += gap;
                }
                int reach = Math.max(1,(step-1)/2);
                u[i] += Math.clamp(dx,-reach,reach);
                v[i] += Math.clamp(dz,-reach,reach);
                break;
            }
        }
    }

    private boolean inside(int i, double x, double y) {
        return Math.abs(x-cellU[i]) <= step*.5 && Math.abs(y-cellV[i]) <= step*.5;
    }

    private boolean line(int i) {
        var kind = graph.nodes().get(i).kind();
        return lanes[i] != null || kind.bore() && kind != Kind.VALVE;
    }

    private static double distance(double x, double y, int ax, int ay, int bx, int by) {
        double dx = x - Math.clamp(x,Math.min(ax,bx),Math.max(ax,bx));
        double dy = y - Math.clamp(y,Math.min(ay,by),Math.max(ay,by));
        return dx*dx + dy*dy;
    }

    private double aim(int i, double x, double y) {
        int px = u[i], py = v[i];
        double best = distance(x,y,px,py,px,py);
        if (!line(i)) return best;
        for (var face : Direction.Plane.HORIZONTAL) {
            if ((arms[i] & LoomPart.bit(face)) == 0) continue;
            int bx = face.getStepX() == 0 ? px : cellU[i]+face.getStepX()*step/2;
            int by = face.getStepZ() == 0 ? py : cellV[i]+face.getStepZ()*step/2;
            best = Math.min(best,distance(x,y,px,py,bx,by));
        }
        return best;
    }

    int hit(double x, double y) {
        if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) return -1;
        int best = -1;
        double nearest = Double.POSITIVE_INFINITY;
        // Start after the pinned fitting, so a true projection tie is still
        // selectable on a zoomed-out drawing or at a crossing.
        for (int k = 1; k <= u.length; k++) {
            int i = (picked + k) % u.length;
            if (!inside(i,x,y)) continue;
            double distance = aim(i,x,y);
            if (distance < nearest) {
                nearest = distance;
                best = i;
            }
        }
        return best;
    }

    void select(int index) { picked = index; }

    void render(GuiGraphicsExtractor g, Font font, int x, int y, BitSet thrown, int[] group, int row,
                int hover, Weather sky, boolean pump) {
        g.fill(x,y,x+SIZE,y+SIZE,0xff0d1820);
        for (int i = 4; i < SIZE; i+=8) for (int j = 4; j < SIZE; j+=8)
            g.fill(x+i,y+j,x+i+1,y+j+1,0xff1c313b);
        int r = Math.min(3,Math.max(1,step/7));
        g.enableScissor(x,y,x+SIZE,y+SIZE);
        // Draw suppressed passages first so the lit bore of a crossing stays continuous.
        for (int layer = 0; layer < 2; layer++) {
            for (var edge : graph.edges()) {
                int a = edge.first(), b = edge.second();
                boolean on = group[a] == row && group[b] == row && edge.open(graph.nodes(),thrown);
                if (on != (layer == 1)) continue;
                route(g,x,y,a,b,edge.face(),r,on ? WATER : DIM);
            }
            for (int i = 0; i < u.length; i++) {
                var node = graph.nodes().get(i);
                if ((group[i] == row) != (layer == 1)) continue;
                int cx = x + u[i], cy = y + v[i];
                if (node.kind() == Kind.VALVE) {
                    valve(g,cx,cy,node,thrown.get(node.slot()),layer == 1);
                } else if (line(i)) {
                    if (node.kind() != Kind.CROSSING)
                        stroke(g,cx,cy,cx,cy,r,layer == 1 ? WATER : DIM);
                } else {
                    int size = Math.min(10, (step-1)/2);
                    int tint = node.kind().store() ? WATER
                            : node.kind().source() || node.kind().dock() && !node.filling(thrown) ? GREEN : COPPER;
                    g.fill(cx-size,cy-size,cx+size+1,cy+size+1,layer == 1 ? tint : DIM);
                    if (size >= 3) g.fill(cx-size+1,cy-size+1,cx+size,cy+size,PLATE);
                    if (size >= 9) g.item(survey.cells().get(node.slot()).shape()
                            .getBlock().asItem().getDefaultInstance(),cx-8,cy-8);
                    else if (size >= 3) g.fill(cx-1,cy-1,cx+2,cy+2,layer == 1 ? tint : DIM);
                }
            }
        }
        if (picked >= 0 && group[picked] == row) cursor(g,x,y,picked,COPPER);
        if (hover >= 0 && hover < u.length) cursor(g,x,y,hover,WHITE);
        g.disableScissor();
        if (hover >= 0 && hover < u.length) tooltip(g,font,hover,thrown,sky,pump);
    }

    private static void stroke(GuiGraphicsExtractor g, int ax, int ay, int bx, int by, int width, int color) {
        int before = (width-1)/2, after = width-before;
        g.fill(Math.min(ax,bx)-before,Math.min(ay,by)-before,
                Math.max(ax,bx)+after,Math.max(ay,by)+after,color);
    }

    private void route(GuiGraphicsExtractor g, int x, int y, int a, int b, int face, int width, int color) {
        int ax = x+u[a], bx = x+u[b], ay = y+v[a], by = y+v[b];
        if (cellU[a] != cellU[b]) {
            if (ay == by) {
                stroke(g,ax,ay,bx,by,width,color);
                return;
            }
            int seam = x+(cellU[a]+cellU[b])/2;
            stroke(g,ax,ay,seam,ay,width,color);
            stroke(g,seam,ay,seam,by,width,color);
            stroke(g,seam,by,bx,by,width,color);
        } else if (cellV[a] != cellV[b]) {
            if (ax == bx) {
                stroke(g,ax,ay,bx,by,width,color);
                return;
            }
            int seam = y+(cellV[a]+cellV[b])/2;
            stroke(g,ax,ay,ax,seam,width,color);
            stroke(g,ax,seam,bx,seam,width,color);
            stroke(g,bx,seam,bx,by,width,color);
        } else if (face <= 1) {
            // A vertical run has no world-space length in this top view.
            // Show a hollow collar rather than drawing a false horizontal arm.
            int cx = (ax+bx)/2, cy = (ay+by)/2;
            int radius = Math.min(2,(step-1)/2);
            g.fill(cx-radius,cy-radius,cx+radius+1,cy+radius+1,color);
            g.fill(cx-radius+1,cy-radius+1,cx+radius,cy+radius,PLATE);
        }
    }

    private void cursor(GuiGraphicsExtractor g, int x, int y, int i, int color) {
        int cx = x+u[i], cy = y+v[i];
        int r = line(i) ? Math.min(4,Math.max(1,step/5)) : Math.min(10,step/2);
        g.fill(cx-r,cy-r,cx-r+1,cy+r+1,color);
        g.fill(cx+r,cy-r,cx+r+1,cy+r+1,color);
    }

    private void valve(GuiGraphicsExtractor g, int x, int y, Node node, boolean thrown, boolean in) {
        int b = Math.min(6,step/2);
        g.fill(x-b,y-b,x+b,y+b,COPPER);
        if (b < 3) return;
        g.fill(x-b+1,y-b+1,x+b-1,y+b-1,PLATE);
        int live = thrown ? node.shift() : node.rest();
        var turn = planner.turn();
        for (var face : net.minecraft.core.Direction.values()) {
            if ((live & (1 << face.ordinal())) == 0) continue;
            var d = turn.rotate(face);
            int dx = d.getStepX() * b, dz = d.getStepZ() * b;
            g.fill(x+Math.min(0,dx)-1,y+Math.min(0,dz)-1,x+Math.max(0,dx)+1,y+Math.max(0,dz)+1,in ? WATER : WHITE);
        }
    }

    private void tooltip(GuiGraphicsExtractor g, Font font, int i, BitSet thrown, Weather sky, boolean pump) {
        var node = graph.nodes().get(i);
        var delta = points.get(i);
        var at = planner.anchor();
        var lines = new ArrayList<Component>();
        var lane = lanes[i];
        lines.add(lane == null ? survey.cells().get(node.slot()).shape().getBlock().getName()
                : lane.kind().item().getDefaultInstance().getHoverName());
        lines.add(at == null ? text("feed.offset",delta.toShortString())
                : text("feed.location",at.offset(delta).toShortString()));
        if (lane != null) lines.add(text("water.bore",lane.x(),lane.y(),lane.z()));
        if (node.kind() == Kind.VALVE) {
            lines.add(text(thrown.get(node.slot()) ? "water.throw_b" : "water.throw_a"));
        } else if (node.kind().store()) {
            lines.add(text("water.protected",EngineeringUnits.volume(node.floor()),EngineeringUnits.volume(node.rating())));
            lines.add(text("water.roof",node.area()));
        } else if (node.kind().dock()) {
            lines.add(text(node.filling(thrown) ? "water.bucket_fill" : "water.bucket_pour",
                    EngineeringUnits.flowPerMinute(node.rating())));
        } else if (node.kind() == Kind.RIVER) {
            lines.add(text("water.in", EngineeringUnits.flowPerMinute(pump ? WaterSketch.PUMP : 0)));
        } else if (node.kind() == Kind.CONDITIONAL || node.kind() == Kind.TRANSFER) {
            lines.add(text("water.unpriced"));
        } else if (node.kind() == Kind.JACKET) {
            lines.add(text("water.jacket"));
        } else if (node.kind() == Kind.FURNACE) {
            lines.add(text("water.out",EngineeringUnits.flowPerMinute(node.rating())));
        } else if (node.kind().load()) {
            lines.add(text("water.out",EngineeringUnits.flowPerMinute(node.draw(sky))));
        } else lines.add(text("water.pick"));
        g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
    }
}
