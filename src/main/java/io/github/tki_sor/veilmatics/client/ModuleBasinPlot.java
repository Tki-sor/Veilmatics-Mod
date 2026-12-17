package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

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
import net.minecraft.network.chat.Component;

/// A traced plan, not an x/z flood fill. Switches and overpasses belong to
/// individual passages; successive picks on the same stack cycle its members.
final class ModuleBasinPlot {
    static final int SIZE = 136;
    private static final int DIM = 0xff34515d, WATER = 0xff51cfe8, COPPER = 0xffffb362;
    private static final int WHITE = 0xffedf6ee, GREEN = 0xff6ce6ba, PLATE = 0xff11212b;
    private final ModulePlanner planner;
    private final Report survey;
    private final WaterSketch graph;
    private final int[] u, v;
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
        u = new int[points.size()];
        v = new int[points.size()];
        for (int i = 0; i < points.size(); i++) {
            u[i] = (SIZE - step*(east+west))/2 + points.get(i).getX()*step;
            v[i] = (SIZE - step*(south+north))/2 + points.get(i).getZ()*step;
        }
    }

    private boolean inside(int i, double x, double y) {
        double dx = x-u[i]+step/2, dy = y-v[i]+step/2;
        return dx >= 0 && dy >= 0 && dx < step && dy < step;
    }

    int hit(double x, double y) {
        if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) return -1;
        int best = -1;
        for (int k = 1; k <= u.length; k++) {
            int i = (picked + k) % u.length;
            if (!inside(i,x,y)) continue;
            if (picked >= 0 && inside(picked,x,y)) return i;
            if (graph.nodes().get(i).kind() == Kind.VALVE) return i;
            if (best < 0 || graph.nodes().get(best).kind().bore()) best = i;
        }
        return best;
    }

    void select(int index) { picked = index; }

    void render(GuiGraphicsExtractor g, Font font, int x, int y, BitSet thrown, int[] group, int row,
                int hover, Weather sky, boolean pump) {
        g.fill(x,y,x+SIZE,y+SIZE,0xff0d1820);
        for (int i = 4; i < SIZE; i+=8) for (int j = 4; j < SIZE; j+=8)
            g.fill(x+i,y+j,x+i+1,y+j+1,0xff1c313b);
        int r = Math.min(3,Math.max(1,step/5));
        // Draw suppressed passages first so the lit bore of a crossing stays continuous.
        for (int layer = 0; layer < 2; layer++) {
            for (var edge : graph.edges()) {
                int a = edge.first(), b = edge.second();
                boolean on = group[a] == row && group[b] == row && edge.open(graph.nodes(),thrown);
                if (on != (layer == 1)) continue;
                g.fill(x+Math.min(u[a],u[b])-r,y+Math.min(v[a],v[b])-r,
                        x+Math.max(u[a],u[b])+r,y+Math.max(v[a],v[b])+r,on ? WATER : DIM);
            }
            for (int i = 0; i < u.length; i++) {
                var node = graph.nodes().get(i);
                if ((group[i] == row) != (layer == 1)) continue;
                int cx = x + u[i], cy = y + v[i];
                if (node.kind() == Kind.VALVE) {
                    valve(g,cx,cy,node,thrown.get(node.slot()),layer == 1);
                } else if (node.kind().bore()) {
                    if (node.kind() != Kind.CROSSING)
                        g.fill(cx-r,cy-r,cx+r,cy+r,layer == 1 ? WATER : DIM);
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
        if (hover >= 0 && hover < u.length) {
            int l = x+u[hover]-step/2, t = y+v[hover]-step/2;
            g.fill(l,t+step-1,l+step,t+step,WHITE);
            tooltip(g,font,hover,thrown,sky,pump);
        }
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
        lines.add(survey.cells().get(node.slot()).shape().getBlock().getName());
        lines.add(at == null ? text("feed.offset",delta.toShortString())
                : text("feed.location",at.offset(delta).toShortString()));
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
        } else if (node.kind().load()) {
            lines.add(text("water.out",EngineeringUnits.flowPerMinute(node.draw(sky))));
        } else lines.add(text("water.pick"));
        g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
    }
}
