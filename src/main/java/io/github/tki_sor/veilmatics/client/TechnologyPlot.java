package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.research.ResearchView;
import java.math.BigInteger;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.TechnologyChart.*;

/// The trace and its termini are drawn in GUI pixels, even at the smallest overview.
/// No item models are baked by the chart. Labels vanish before they become illegible.
final class TechnologyPlot {
    static final int INK = 0xff0e1e26, BACK = 0xff122832, PANEL = 0xff172f39,
            TEXT = 0xffe2eee9, SOFT = 0xffa2bac0, DIM = 0xff7998a2, EDGE = 0xff36535d,
            MINT = 0xff6ce1cf, COPPER = 0xffefae69, AMBER = 0xffffbe60;
    // Below this scale the nearest row would collide with the baseline.
    private static final double LABEL_Z = .395;
    private static final int FUTURE = 0xff548e9c;
    private final TechnologyChart chart;
    private final Viewport map;
    private final Font font;
    private final GuiGraphicsExtractor g;
    private final ResearchView view;
    private final String selected, field, query;
    private final int radius, mx, my;
    private final double phase;
    private final boolean reduced;

    TechnologyPlot(TechnologyChart chart, Viewport map, GuiGraphicsExtractor g, Font font,
                   ResearchView view, String selected, String field, String query, double seconds) {
        this.chart = chart;
        this.map = map;
        this.g = g;
        this.font = font;
        this.view = view;
        this.selected = selected;
        this.field = field;
        this.query = query;
        this.radius = Math.clamp((int)Math.round(map.z * 16), 7, 32);
        this.mx = g.mouseX();
        this.my = g.mouseY();
        this.phase = seconds;
        reduced = WorkshopMotion.reduced();
    }

    static @Nullable Node pick(TechnologyChart chart, Viewport map, double x, double y) {
        if (!map.contains(x,y)) return null;
        int r = Math.clamp((int)Math.round(map.z * 16), 7, 32);
        for (var n : chart.nodes()) {
            double dx = Math.abs(map.screenX(n.x()) - x), dy = y - map.screenY(n.y());
            if (dx <= r + 2 && Math.abs(dy) <= r + 2) return n;
            if (map.z >= LABEL_Z && dy > r && dy < r + 15 && dx < PITCH * map.z * .44) return n;
        }
        return null;
    }

    static boolean available(Node n, ResearchView view) {
        for (var id : n.tech().prerequisites()) if (!view.known(id)) return false;
        return true;
    }

    static BigInteger joules(ResearchView view, String id) {
        var energy = view.invested(id);
        return id.equals(view.project()) ? energy.add(BigInteger.valueOf(view.inFlightJ())) : energy;
    }

    static int portion(ResearchView view, String id, int span) {
        if (view.known(id)) return span;
        BigInteger need = view.required(id);
        if (need.signum() <= 0) return 0;
        return joules(view,id).multiply(BigInteger.valueOf(span)).divide(need).min(BigInteger.valueOf(span)).intValue();
    }

    void draw() {
        int l = map.left, t = map.top, r = l+map.width, b = t+map.height;
        g.enableScissor(l,t,r,b);
        g.fillGradient(l,t,r,b,0xff10242d,0xff0b1b23);
        grid(l,t,r,b);
        for (int stage = 0; stage < 3; stage++) {
            for (var wire : chart.wires()) {
                int kind = emphasis(wire);
                if (stage == kind) trace(wire, kind);
            }
        }
        Node hover = pick(chart,map,mx,my);
        for (var n : chart.nodes()) {
            int x = map.screenX(n.x()), y = map.screenY(n.y());
            if (x + 88 < l || x - 88 > r || y + radius + 16 < t || y - radius > b) continue;
            drawNode(n, x, y, hover == n);
        }
        g.disableScissor();
    }

    private void grid(int left, int top, int right, int bottom) {
        int pitch = Math.max(20,(int)Math.round(34*map.z));
        int x0 = left + Math.floorMod(map.screenX(0)-left,pitch);
        int y0 = top + Math.floorMod(map.screenY(0)-top,pitch);
        for (int x=x0; x<right; x+=pitch) {
            for (int y=y0; y<bottom; y+=pitch) g.fill(x,y,x+1,y+1,0xff29434e);
        }
        // Range marks slide with the map rather than with the mouse.
        for (int x=map.screenX(0); x<=map.screenX(chart.xMax); x+=Math.max(1,(int)Math.round(PITCH*map.z))) {
            g.fill(x,top,x+1,top+4,EDGE);
            g.fill(x,bottom-4,x+1,bottom,EDGE);
        }
    }

    private int emphasis(Wire w) {
        if (w.to().id().equals(selected) || chart.before(w.to().id())) return 2;
        if (w.from().id().equals(selected) || chart.after(w.from().id())) return 1;
        return 0;
    }

    private void trace(Wire w, int kind) {
        int x1=map.screenX(w.from().x())+radius, x2=map.screenX(w.to().x())-radius;
        int y1=map.screenY(w.from().y());
        int offset=(int)Math.round(w.inlet()*radius/16.0);
        int y2=map.screenY(w.to().y())+offset;
        if (x2<map.left || x1>map.left+map.width || x2<=x1) return;
        boolean powered = view.known(w.from().id());
        int color = kind==0 ? powered ? 0xff396e73 : 0xff29434e : powered ? MINT : kind==2 ? COPPER : FUTURE;
        int x = map.screenX(w.channel());
        int y = y1;
        if (w.bypass()>=0) {
            int stem = map.screenX(w.bypass());
            y = map.screenY(w.from().y()+STEP*(map.z < .79 ? .75 : .61));
            wire(x1,y1,stem,y1,color);
            wire(stem,y1,stem,y,color);
            x1 = stem;
        }
        wire(x1,y,x,y,color);
        if (y!=y2) wire(x,y,x,y2,color);
        wire(x,y2,x2,y2,color);
        if (kind>0 && y!=y2 && map.z>.75) {
            g.fill(x-1,y-1,x+2,y+2,color);
            g.fill(x-1,y2-1,x+2,y2+2,color);
        }
        if (x2-x>=8 && kind>0) {
            g.fill(x2-5,y2-1,x2-3,y2+2,color);
            g.fill(x2-6,y2-2,x2-5,y2+3,color);
        }
        if (!reduced && w.to().id().equals(view.project()) && view.watts()>0 && !view.paused()) {
            int a = x + (int)((phase*.78 % 1) * (x2-x));
            g.fill(a-2,y2-1,a+1,y2+2,0xffffd5a3);
        }
    }

    private void wire(int x1,int y1,int x2,int y2,int color) {
        int l = Math.min(x1,x2), r = Math.max(x1,x2)+1, t = Math.min(y1,y2), b = Math.max(y1,y2)+1;
        if (r-l == 1 && b-t > 6) g.fill(l-1,t+2,r+1,b-2,INK);
        else if (b-t == 1 && r-l > 6) g.fill(l+2,t-1,r-2,b+1,INK);
        g.fill(l,t,r,b,color);
    }

    private void drawNode(Node n, int x, int y, boolean hovered) {
        boolean chosen = n.id().equals(selected), active = n.id().equals(view.project());
        boolean known = view.known(n.id()), free = available(n,view);
        boolean directed = chart.before(n.id()) || chart.after(n.id());
        boolean hit = (field.isEmpty() || n.tech().field().equals(field)) && n.matches(query);
        boolean dim = !chosen && !hovered && !active && (!hit || !directed && field.isEmpty() && query.isEmpty());
        int rim = active ? view.paused() ? AMBER : COPPER : known ? MINT : free ? 0xff9fbfc4 : EDGE;
        if (dim && !known) rim = 0xff39555e;
        if (hovered || chosen) {
            cut(g,x,y,radius+3,chosen ? 0xff614733 : 0xff355462);
            brackets(g,x,y,radius+4,chosen ? COPPER : TEXT);
        }
        cut(g,x,y,radius,rim);
        cut(g,x,y,radius-1,active ? 0xff463528 : known ? 0xff173b3d : free ? 0xff25444e : 0xff162a34);
        int size = Math.min(46,2*radius-4);
        icon(g,n.icon(),x,y,size);
        if (!active && !chosen && !hovered && (dim || !known && !free)) {
            cut(g,x,y,radius-1, dim && !hit ? 0x9610212a : dim && !free ? 0x6510212a : 0x3b10212a);
        }
        if (known) {
            int px=x+radius-2, py=y-radius+3;
            g.fill(px-4,py-3,px+4,py+4,0xff112a32);
            check(g,px,py,MINT);
        } else if (active || view.invested(n.id()).signum()>0) {
            int sizeX = radius * 2 - 4;
            int filled = portion(view,n.id(),sizeX);
            g.fill(x-radius+2,y+radius-1,x+radius-2,y+radius+1,0xff584b40);
            if (filled>0) g.fill(x-radius+2,y+radius-1,x-radius+2+filled,y+radius+1,COPPER);
            if (view.paused() && active) {
                g.fill(x+radius-3,y-radius,x+radius-1,y-radius+6,AMBER);
                g.fill(x+radius,y-radius,x+radius+2,y-radius+6,AMBER);
            }
        } else if (view.queue().contains(n.id())) {
            String rank = Integer.toString(view.queue().indexOf(n.id())+1);
            g.text(font,rank,x+radius-3,y-radius-2,COPPER,true);
        }
        int span = (int)(map.z * PITCH)-8;
        String title = n.tech().title().getString();
        if (map.z >= LABEL_Z) {
            int tint = hovered ? TEXT : chosen || active ? COPPER : dim ? 0xff77949c : known ? MINT : free ? TEXT : SOFT;
            float textScale = (float)Math.clamp(Math.min(span/(double)Math.max(1,font.width(title)),map.z*2),.71,1);
            int capacity = (int)(span/textScale);
            if (font.width(title)>capacity)
                title = font.plainSubstrByWidth(title,capacity-font.width("…"))+"…";
            int base = y+radius+(map.z<.45?2:map.z<.58?4:5);
            int half = (font.width(title)+1)/2;
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(x,base);
            pose.scale(textScale,textScale);
            g.fill(-half-1,-1,half+1,9,0xf210222b);
            g.text(font,title,-half,0,tint,false);
            pose.popMatrix();
        }
        if (hovered && (map.z<LABEL_Z || title.endsWith("…")))
            g.setTooltipForNextFrame(n.tech().title(),mx,my);
    }

    static void icon(GuiGraphicsExtractor g, ItemStack item, int x, int y, int size) {
        if (item.isEmpty() || size<=0) return;
        var p = g.pose();
        p.pushMatrix();
        p.translate(x-size/2f,y-size/2f);
        p.scale(size/16f,size/16f);
        g.item(item,0,0);
        p.popMatrix();
    }

    static void cut(GuiGraphicsExtractor g, int x, int y, int radius, int color) {
        if (radius<=0) return;
        int bevel = Math.clamp(radius/3,2,6);
        g.fill(x-radius,y-radius+bevel,x+radius,y+radius-bevel,color);
        for (int d = 0; d < bevel; d++) {
            int m = radius-bevel+d;
            g.fill(x-m,y-radius+d,x+m,y-radius+d+1,color);
            g.fill(x-m,y+radius-d-1,x+m,y+radius-d,color);
        }
    }

    static void brackets(GuiGraphicsExtractor g,int x,int y,int d,int color) {
        for (int i=-1; i<=1; i+=2) for (int j=-1; j<=1; j+=2) {
            int u=x+i*d, v=y+j*d;
            g.fill(Math.min(u,u-4*i),v,Math.max(u,u-4*i)+1,v+1,color);
            g.fill(u,Math.min(v,v-4*j),u+1,Math.max(v,v-4*j)+1,color);
        }
    }

    static void check(GuiGraphicsExtractor g,int x,int y,int color) {
        g.fill(x-3,y,x-2,y+1,color);
        g.fill(x-2,y+1,x,y+2,color);
        for (int i=0; i<4; i++) g.fill(x+i,y+1-i,x+i+1,y+2-i,color);
    }
}
